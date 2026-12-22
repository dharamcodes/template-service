package com.example.app.workflow.service.impl;

import com.example.app.exception.AppException;
import com.example.app.exception.constant.ErrorType;
import com.example.app.security.constant.RoleType;
import com.example.app.security.helper.IdentityContextUtils;
import com.example.app.workflow.constant.EpisodeWorkflowState;
import com.example.app.workflow.mapper.EpisodeWorkflowServiceMapper;
import com.example.app.workflow.model.entity.EpisodeWorkflowEntity;
import com.example.app.workflow.model.entity.StateTransitionRecord;
import com.example.app.workflow.model.request.CreateEpisodeWorkflowRequest;
import com.example.app.workflow.model.request.UpdateEpisodeWorkflowRequest;
import com.example.app.workflow.model.response.EpisodeWorkflowPageResponse;
import com.example.app.workflow.model.response.EpisodeWorkflowResponse;
import com.example.app.workflow.model.response.EpisodeWorkflowStateResponse;
import com.example.app.workflow.observer.EpisodeWorkflowSchedulerObserver;
import com.example.app.workflow.repository.EpisodeWorkflowRepository;
import com.example.app.workflow.service.EpisodeWorkflowService;
import com.example.app.workflow.service.EpisodeWorkflowTransitionExecutor;
import com.example.app.workflow.service.EpisodeWorkflowTransitionExecutor.CrudUpdateCommand;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class EpisodeWorkflowServiceImpl implements EpisodeWorkflowService {

    private static final Pattern IDENTIFIER_PATTERN = Pattern.compile("^[A-Za-z0-9._:-]+$");
    private static final int MAX_IDENTIFIER_LENGTH = 128;
    private static final int MIN_PAGE_SIZE = 1;
    private static final int MAX_PAGE_SIZE = 100;
    private static final String METRIC_TRANSITIONS = "workflow.transitions.total";
    private static final String SOURCE_API = "api";

    private final EpisodeWorkflowRepository repository;
    private final EpisodeWorkflowTransitionExecutor transitionExecutor;
    private final EpisodeWorkflowServiceMapper mapper;
    private final EpisodeWorkflowSchedulerObserver observer;
    private final MongoTemplate mongoTemplate;
    private final Clock clock;
    private final MeterRegistry meterRegistry;

    @Override
    public EpisodeWorkflowResponse create(CreateEpisodeWorkflowRequest request, String caller) {
        String episodeId = request.episodeId().trim();
        String seriesId = request.seriesId().trim();
        String title = request.title().trim();
        Instant now = Instant.now(clock);

        EpisodeWorkflowEntity entity = mapper.requestToEntity(request);
        entity.setEpisodeId(episodeId);
        entity.setSeriesId(seriesId);
        entity.setTitle(title);
        entity.setState(EpisodeWorkflowState.CREATED);
        entity.setStateUpdatedAt(now);
        entity.setTransitionHistory(
                new ArrayList<>(
                        List.of(
                                new StateTransitionRecord(
                                        null, EpisodeWorkflowState.CREATED, now, caller, "Episode workflow created"))));
        entity.setCreatedBy(caller);
        entity.setCreatedAt(now);
        entity.setUpdatedBy(caller);
        entity.setUpdatedAt(now);

        EpisodeWorkflowEntity saved = repository.save(entity);
        recordTransitionMetric("NONE", EpisodeWorkflowState.CREATED.name());
        log.info(
                "Created episode workflow episodeId='{}' by caller='{}'",
                IdentityContextUtils.sanitizeForLog(episodeId),
                IdentityContextUtils.sanitizeForLog(caller));
        return mapper.entityToResponse(saved);
    }

    @Override
    public EpisodeWorkflowResponse getByEpisodeId(String episodeId, String caller) {
        EpisodeWorkflowEntity entity = loadAuthorizedEpisode(episodeId, caller);
        return mapper.entityToResponse(entity);
    }

    @Override
    public EpisodeWorkflowStateResponse getState(String episodeId, String caller) {
        EpisodeWorkflowEntity entity = loadAuthorizedEpisode(episodeId, caller);
        return mapper.toStateResponse(entity, Instant.now(clock));
    }

    @Override
    public EpisodeWorkflowPageResponse list(
            String seriesId, EpisodeWorkflowState state, int page, int size, String caller) {
        int clampedPage = Math.max(0, page);
        int clampedSize = Math.clamp(size, MIN_PAGE_SIZE, MAX_PAGE_SIZE);

        Query query = buildListQuery(seriesId, state, caller);
        long totalElements = mongoTemplate.count(query, EpisodeWorkflowEntity.class);
        query.with(Sort.by(Sort.Direction.ASC, "scheduledAt", "createdAt"))
                .skip((long) clampedPage * clampedSize)
                .limit(clampedSize);

        List<EpisodeWorkflowResponse> items =
                mongoTemplate.find(query, EpisodeWorkflowEntity.class).stream().map(mapper::entityToResponse).toList();
        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / clampedSize);
        return new EpisodeWorkflowPageResponse(items, clampedPage, clampedSize, totalElements, totalPages);
    }

    @Override
    public EpisodeWorkflowResponse update(String episodeId, UpdateEpisodeWorkflowRequest request, String caller) {
        EpisodeWorkflowEntity existing = loadAuthorizedEpisode(episodeId, caller);
        String effectiveSeriesId = normalizeOptionalSeriesId(request.seriesId(), existing.getSeriesId());
        String effectiveTitle = normalizeOptionalTitle(request.title(), existing.getTitle());
        Integer effectiveSeason = request.seasonNumber() != null ? request.seasonNumber() : existing.getSeasonNumber();
        Integer effectiveEpisode =
                request.episodeNumber() != null ? request.episodeNumber() : existing.getEpisodeNumber();

        Instant now = Instant.now(clock);
        TransitionPlan plan = computeTransitionPlan(existing, request, caller, now);

        CrudUpdateCommand command =
                new CrudUpdateCommand(
                        existing.getEpisodeId(),
                        existing.getState(),
                        existing.getVersion(),
                        effectiveSeriesId,
                        effectiveTitle,
                        effectiveSeason,
                        effectiveEpisode,
                        plan.targetState(),
                        plan.scheduledAt(),
                        plan.durationSeconds(),
                        plan.endsAt(),
                        plan.transitions().isEmpty() ? existing.getStateUpdatedAt() : now,
                        now,
                        caller,
                        plan.transitions());

        EpisodeWorkflowEntity updated =
                transitionExecutor
                        .applyCrudUpdate(command)
                        .orElseThrow(() -> resolveUpdateConflict(existing.getEpisodeId()));

        for (StateTransitionRecord record : plan.transitions()) {
            recordTransitionMetric(record.fromState().name(), record.toState().name());
        }
        if (plan.targetState() == EpisodeWorkflowState.SCHEDULED) {
            observer.notifyScheduleUpdated();
        }
        return mapper.entityToResponse(updated);
    }

    @Override
    public void delete(String episodeId, String caller) {
        EpisodeWorkflowEntity existing = loadAuthorizedEpisode(episodeId, caller);
        repository.deleteByEpisodeId(existing.getEpisodeId());
        log.info(
                "Deleted episode workflow episodeId='{}' by caller='{}'",
                IdentityContextUtils.sanitizeForLog(existing.getEpisodeId()),
                IdentityContextUtils.sanitizeForLog(caller));
    }

    private EpisodeWorkflowEntity loadAuthorizedEpisode(String rawEpisodeId, String caller) {
        String normalizedId = normalizeEpisodeId(rawEpisodeId);
        EpisodeWorkflowEntity entity =
                repository.findByEpisodeId(normalizedId).orElseThrow(() -> new AppException(ErrorType.DATA_NOT_FOUND));
        authorizeAccess(entity, caller);
        return entity;
    }

    private void authorizeAccess(EpisodeWorkflowEntity entity, String caller) {
        if (!caller.equals(entity.getCreatedBy()) && !isManagerOrAbove()) {
            throw new AppException(ErrorType.ACCESS_DENIED);
        }
    }

    private boolean isManagerOrAbove() {
        return IdentityContextUtils.getHighestRole().map(role -> role.isAtLeast(RoleType.APP_MANAGER)).orElse(false);
    }

    private Query buildListQuery(String seriesId, EpisodeWorkflowState state, String caller) {
        List<Criteria> criteria = new ArrayList<>();
        if (seriesId != null && !seriesId.isBlank()) {
            criteria.add(Criteria.where("seriesId").is(seriesId.trim()));
        }
        if (state != null) {
            criteria.add(Criteria.where("state").is(state));
        }
        if (!isManagerOrAbove()) {
            criteria.add(Criteria.where("createdBy").is(caller));
        }
        Query query = new Query();
        if (!criteria.isEmpty()) {
            query.addCriteria(new Criteria().andOperator(criteria.toArray(new Criteria[0])));
        }
        return query;
    }

    private TransitionPlan computeTransitionPlan(
            EpisodeWorkflowEntity existing, UpdateEpisodeWorkflowRequest request, String caller, Instant now) {
        return switch (existing.getState()) {
            case PLAYING, COMPLETED -> throw new AppException(ErrorType.INVALID_STATE_TRANSITION);
            case CREATED, WAITING -> planFromCreatedOrWaiting(existing.getState(), request, caller, now);
            case SCHEDULED -> planFromScheduled(existing, request);
        };
    }

    private TransitionPlan planFromCreatedOrWaiting(
            EpisodeWorkflowState currentState, UpdateEpisodeWorkflowRequest request, String caller, Instant now) {
        boolean hasSchedule = request.scheduledAt() != null;
        boolean hasDuration = request.durationSeconds() != null;
        if (hasSchedule != hasDuration) {
            throw new AppException(ErrorType.VALIDATION_FAILED);
        }

        List<StateTransitionRecord> transitions = new ArrayList<>();
        if (currentState == EpisodeWorkflowState.CREATED) {
            transitions.add(
                    new StateTransitionRecord(
                            EpisodeWorkflowState.CREATED,
                            EpisodeWorkflowState.WAITING,
                            now,
                            caller,
                            "Episode metadata updated"));
        }
        if (hasSchedule) {
            transitions.add(
                    new StateTransitionRecord(
                            EpisodeWorkflowState.WAITING,
                            EpisodeWorkflowState.SCHEDULED,
                            now,
                            caller,
                            "Episode scheduled for playback"));
            Instant endsAt = request.scheduledAt().plusSeconds(request.durationSeconds());
            return new TransitionPlan(
                    EpisodeWorkflowState.SCHEDULED,
                    request.scheduledAt(),
                    request.durationSeconds(),
                    endsAt,
                    transitions);
        }
        return new TransitionPlan(EpisodeWorkflowState.WAITING, null, null, null, transitions);
    }

    private TransitionPlan planFromScheduled(EpisodeWorkflowEntity existing, UpdateEpisodeWorkflowRequest request) {
        Instant scheduledAt = request.scheduledAt() != null ? request.scheduledAt() : existing.getScheduledAt();
        Long durationSeconds =
                request.durationSeconds() != null ? request.durationSeconds() : existing.getDurationSeconds();
        Instant endsAt = scheduledAt.plusSeconds(durationSeconds);
        return new TransitionPlan(EpisodeWorkflowState.SCHEDULED, scheduledAt, durationSeconds, endsAt, List.of());
    }

    private AppException resolveUpdateConflict(String episodeId) {
        EpisodeWorkflowEntity latest =
                repository.findByEpisodeId(episodeId).orElseThrow(() -> new AppException(ErrorType.DATA_NOT_FOUND));
        if (latest.getState() == EpisodeWorkflowState.PLAYING || latest.getState() == EpisodeWorkflowState.COMPLETED) {
            return new AppException(ErrorType.INVALID_STATE_TRANSITION);
        }
        return new AppException(ErrorType.DATA_EXISTS);
    }

    private String normalizeEpisodeId(String rawEpisodeId) {
        if (rawEpisodeId == null || rawEpisodeId.isBlank()) {
            throw new AppException(ErrorType.INVALID_PARAMETER);
        }
        String trimmed = rawEpisodeId.trim();
        if (trimmed.length() > MAX_IDENTIFIER_LENGTH || !IDENTIFIER_PATTERN.matcher(trimmed).matches()) {
            throw new AppException(ErrorType.INVALID_PARAMETER);
        }
        return trimmed;
    }

    private String normalizeOptionalSeriesId(String rawSeriesId, String fallback) {
        if (rawSeriesId == null) {
            return fallback;
        }
        String trimmed = rawSeriesId.trim();
        if (trimmed.isEmpty()
                || trimmed.length() > MAX_IDENTIFIER_LENGTH
                || !IDENTIFIER_PATTERN.matcher(trimmed).matches()) {
            throw new AppException(ErrorType.VALIDATION_FAILED);
        }
        return trimmed;
    }

    private String normalizeOptionalTitle(String rawTitle, String fallback) {
        if (rawTitle == null) {
            return fallback;
        }
        String trimmed = rawTitle.trim();
        if (trimmed.isEmpty()) {
            throw new AppException(ErrorType.VALIDATION_FAILED);
        }
        return trimmed;
    }

    private void recordTransitionMetric(String from, String to) {
        meterRegistry.counter(METRIC_TRANSITIONS, "from", from, "to", to, "source", SOURCE_API).increment();
    }

    private record TransitionPlan(
            EpisodeWorkflowState targetState,
            Instant scheduledAt,
            Long durationSeconds,
            Instant endsAt,
            List<StateTransitionRecord> transitions) {}
}

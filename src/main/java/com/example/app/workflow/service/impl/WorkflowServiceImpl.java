package com.example.app.workflow.service.impl;

import com.example.app.exception.AppException;
import com.example.app.exception.constant.ErrorType;
import com.example.app.security.helper.IdentityContextUtils;
import com.example.app.workflow.domain.WorkflowSnapshot;
import com.example.app.workflow.domain.WorkflowState;
import com.example.app.workflow.domain.WorkflowStateEvaluation;
import com.example.app.workflow.domain.WorkflowStateEvaluator;
import com.example.app.workflow.mapper.WorkflowMapper;
import com.example.app.workflow.model.entity.WorkflowEntity;
import com.example.app.workflow.model.request.CreateWorkflowRequest;
import com.example.app.workflow.model.request.UpdateWorkflowRequest;
import com.example.app.workflow.model.response.WorkflowPageResponse;
import com.example.app.workflow.model.response.WorkflowResponse;
import com.example.app.workflow.repository.WorkflowRepository;
import com.example.app.workflow.service.WorkflowService;
import com.example.app.workflow.service.WorkflowSnapshotStore;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class WorkflowServiceImpl implements WorkflowService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final String TRANSITION_METRIC = "workflow.transitions.total";

    private final WorkflowRepository workflowRepository;
    private final WorkflowSnapshotStore workflowSnapshotStore;
    private final WorkflowStateEvaluator workflowStateEvaluator;
    private final WorkflowMapper workflowMapper;
    private final MongoTemplate mongoTemplate;
    private final Clock clock;
    private final MeterRegistry meterRegistry;

    @Override
    public WorkflowResponse createWorkflow(CreateWorkflowRequest request, String callerUsername) {
        String trimmedName = normalizeName(request.name());
        workflowStateEvaluator.computeMidpoint(request.startTime(), request.endTime());

        WorkflowEntity entity = workflowMapper.toEntity(request);
        entity.setOwnerUsername(callerUsername);
        entity.setName(trimmedName);
        entity.setNormalizedName(trimmedName.toLowerCase(Locale.ROOT));
        entity.setDescription(normalizeDescription(request.description()));
        entity.setIsActive(true);

        WorkflowEntity saved = workflowRepository.save(entity);
        WorkflowStateEvaluation evaluation = evaluateEntity(saved, clock.instant());
        log.info(
                "Created workflow identifier='{}' for owner='{}' state={}",
                IdentityContextUtils.sanitizeForLog(saved.getIdentifier()),
                IdentityContextUtils.sanitizeForLog(callerUsername),
                evaluation.state());
        return workflowMapper.toResponse(saved, evaluation);
    }

    @Override
    public WorkflowResponse getWorkflow(String identifier) {
        String validId = requireIdentifier(identifier);
        WorkflowSnapshot snapshot = workflowSnapshotStore.findActiveSnapshot(validId);
        if (snapshot == null) {
            throw new AppException(ErrorType.DATA_NOT_FOUND);
        }
        IdentityContextUtils.requireSelfOrAdmin(snapshot.ownerUsername());
        WorkflowStateEvaluation evaluation =
                workflowStateEvaluator.evaluate(
                        snapshot.startTime(),
                        snapshot.endTime(),
                        snapshot.actualStartedAt(),
                        snapshot.actualEndedAt(),
                        clock.instant());
        return workflowMapper.toResponse(snapshot, evaluation);
    }

    @Override
    public WorkflowPageResponse listWorkflows(String callerUsername, int page, int size, WorkflowState stateFilter) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new AppException(ErrorType.VALIDATION_FAILED, "Invalid pagination parameters");
        }
        Instant now = clock.instant();
        Criteria criteria = buildListCriteria(callerUsername, stateFilter, now);

        long totalElements = mongoTemplate.count(Query.query(criteria), WorkflowEntity.class);
        Query pagedQuery =
                Query.query(criteria).with(Sort.by(Sort.Direction.DESC, "createdAt")).with(PageRequest.of(page, size));

        List<WorkflowResponse> items =
                mongoTemplate.find(pagedQuery, WorkflowEntity.class).stream()
                        .map(entity -> workflowMapper.toResponse(entity, evaluateEntity(entity, now)))
                        .toList();

        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / size);
        return new WorkflowPageResponse(items, page, size, totalElements, totalPages);
    }

    @Override
    public WorkflowResponse updateWorkflow(String identifier, UpdateWorkflowRequest request) {
        WorkflowEntity entity = loadActiveWorkflowAuthorized(identifier);
        String trimmedName = normalizeName(request.name());
        workflowStateEvaluator.computeMidpoint(request.startTime(), request.endTime());

        Instant now = clock.instant();
        WorkflowStateEvaluation current = evaluateEntity(entity, now);
        enforceUpdateStateGuards(current.state(), entity, request);

        workflowMapper.merge(request, entity);
        entity.setName(trimmedName);
        entity.setNormalizedName(trimmedName.toLowerCase(Locale.ROOT));
        entity.setDescription(normalizeDescription(request.description()));

        WorkflowEntity saved = workflowRepository.save(entity);
        workflowSnapshotStore.evict(saved.getIdentifier());

        WorkflowStateEvaluation updated = evaluateEntity(saved, now);
        log.info(
                "Updated workflow identifier='{}' state={}",
                IdentityContextUtils.sanitizeForLog(saved.getIdentifier()),
                updated.state());
        return workflowMapper.toResponse(saved, updated);
    }

    @Override
    public void deleteWorkflow(String identifier) {
        WorkflowEntity entity = loadActiveWorkflowAuthorized(identifier);
        entity.setIsActive(false);
        workflowRepository.save(entity);
        workflowSnapshotStore.evict(entity.getIdentifier());
        log.info("Soft-deleted workflow identifier='{}'", IdentityContextUtils.sanitizeForLog(entity.getIdentifier()));
    }

    @Override
    public WorkflowResponse startWorkflow(String identifier) {
        WorkflowEntity entity = loadActiveWorkflowAuthorized(identifier);
        Instant now = clock.instant();
        WorkflowStateEvaluation current = evaluateEntity(entity, now);
        if (current.state() != WorkflowState.SCHEDULED) {
            recordTransitionMetric("start", "rejected");
            throw new AppException(
                    ErrorType.INVALID_STATE_TRANSITION, "Workflow can only be started from SCHEDULED state");
        }
        entity.setActualStartedAt(now);
        WorkflowEntity saved = workflowRepository.save(entity);
        workflowSnapshotStore.evict(saved.getIdentifier());
        recordTransitionMetric("start", "success");
        WorkflowStateEvaluation updated = evaluateEntity(saved, now);
        log.info(
                "Explicitly started workflow identifier='{}' state={} substate={}",
                IdentityContextUtils.sanitizeForLog(saved.getIdentifier()),
                updated.state(),
                updated.substate());
        return workflowMapper.toResponse(saved, updated);
    }

    @Override
    public WorkflowResponse endWorkflow(String identifier) {
        WorkflowEntity entity = loadActiveWorkflowAuthorized(identifier);
        Instant now = clock.instant();
        WorkflowStateEvaluation current = evaluateEntity(entity, now);
        if (current.state() == WorkflowState.ENDED) {
            recordTransitionMetric("end", "rejected");
            throw new AppException(ErrorType.INVALID_STATE_TRANSITION, "Workflow is already ended");
        }
        entity.setActualEndedAt(now);
        WorkflowEntity saved = workflowRepository.save(entity);
        workflowSnapshotStore.evict(saved.getIdentifier());
        recordTransitionMetric("end", "success");
        WorkflowStateEvaluation updated = evaluateEntity(saved, now);
        log.info(
                "Explicitly ended workflow identifier='{}' state={}",
                IdentityContextUtils.sanitizeForLog(saved.getIdentifier()),
                updated.state());
        return workflowMapper.toResponse(saved, updated);
    }

    private void recordTransitionMetric(String action, String outcome) {
        meterRegistry.counter(TRANSITION_METRIC, "action", action, "outcome", outcome).increment();
    }

    private WorkflowEntity loadActiveWorkflowAuthorized(String identifier) {
        String validId = requireIdentifier(identifier);
        WorkflowEntity entity =
                workflowRepository
                        .findByIdentifierAndIsActiveTrue(validId)
                        .orElseThrow(() -> new AppException(ErrorType.DATA_NOT_FOUND));
        IdentityContextUtils.requireSelfOrAdmin(entity.getOwnerUsername());
        return entity;
    }

    private void enforceUpdateStateGuards(
            WorkflowState currentState, WorkflowEntity entity, UpdateWorkflowRequest request) {
        if (currentState == WorkflowState.ENDED) {
            throw new AppException(ErrorType.INVALID_STATE_TRANSITION, "Cannot update an ended workflow");
        }
        if (currentState == WorkflowState.STARTED
                && (!request.startTime().equals(entity.getStartTime())
                        || !request.endTime().equals(entity.getEndTime()))) {
            throw new AppException(
                    ErrorType.INVALID_STATE_TRANSITION, "Cannot modify time window of a started workflow");
        }
    }

    private Criteria buildListCriteria(String callerUsername, WorkflowState stateFilter, Instant now) {
        List<Criteria> predicates = new ArrayList<>();
        predicates.add(Criteria.where("ownerUsername").is(callerUsername));
        predicates.add(Criteria.where("isActive").is(true));
        if (stateFilter != null) {
            predicates.add(buildStateCriteria(stateFilter, now));
        }
        return new Criteria().andOperator(predicates.toArray(Criteria[]::new));
    }

    private Criteria buildStateCriteria(WorkflowState stateFilter, Instant now) {
        return switch (stateFilter) {
            case SCHEDULED ->
                    new Criteria()
                            .andOperator(
                                    Criteria.where("actualStartedAt").is(null),
                                    Criteria.where("actualEndedAt").is(null),
                                    Criteria.where("startTime").gt(now));
            case STARTED ->
                    new Criteria()
                            .andOperator(
                                    Criteria.where("actualEndedAt").is(null),
                                    Criteria.where("endTime").gt(now),
                                    new Criteria()
                                            .orOperator(
                                                    Criteria.where("actualStartedAt").ne(null),
                                                    Criteria.where("startTime").lte(now)));
            case ENDED ->
                    new Criteria()
                            .orOperator(Criteria.where("actualEndedAt").ne(null), Criteria.where("endTime").lte(now));
        };
    }

    private WorkflowStateEvaluation evaluateEntity(WorkflowEntity entity, Instant now) {
        return workflowStateEvaluator.evaluate(
                entity.getStartTime(),
                entity.getEndTime(),
                entity.getActualStartedAt(),
                entity.getActualEndedAt(),
                now);
    }

    private static String requireIdentifier(String identifier) {
        if (identifier == null || identifier.isBlank()) {
            throw new AppException(ErrorType.INVALID_PARAMETER, "Workflow identifier must not be blank");
        }
        return identifier.trim();
    }

    private static String normalizeName(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            throw new AppException(ErrorType.VALIDATION_FAILED, "Workflow name cannot be blank");
        }
        return rawName.trim();
    }

    private static String normalizeDescription(String rawDescription) {
        return rawDescription == null ? null : rawDescription.trim();
    }
}

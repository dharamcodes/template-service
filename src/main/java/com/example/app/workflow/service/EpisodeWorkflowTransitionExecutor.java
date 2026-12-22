package com.example.app.workflow.service;

import com.example.app.workflow.constant.EpisodeWorkflowState;
import com.example.app.workflow.model.entity.EpisodeWorkflowEntity;
import com.example.app.workflow.model.entity.StateTransitionRecord;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class EpisodeWorkflowTransitionExecutor {

    public static final String OBSERVER_ACTOR = "system:workflow-observer";

    private static final String FIELD_EPISODE_ID = "episodeId";
    private static final String FIELD_STATE = "state";
    private static final String FIELD_VERSION = "version";
    private static final String FIELD_SCHEDULED_AT = "scheduledAt";
    private static final String FIELD_ENDS_AT = "endsAt";
    private static final String FIELD_STATE_UPDATED_AT = "stateUpdatedAt";
    private static final String FIELD_UPDATED_AT = "updatedAt";
    private static final String FIELD_UPDATED_BY = "updatedBy";
    private static final String FIELD_TRANSITION_HISTORY = "transitionHistory";

    private final MongoTemplate mongoTemplate;

    public Optional<EpisodeWorkflowEntity> applyCrudUpdate(CrudUpdateCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        Query query =
                Query.query(
                        Criteria.where(FIELD_EPISODE_ID)
                                .is(command.episodeId())
                                .and(FIELD_STATE)
                                .is(command.expectedState())
                                .and(FIELD_VERSION)
                                .is(command.expectedVersion()));

        Update update =
                new Update()
                        .set("seriesId", command.seriesId())
                        .set("title", command.title())
                        .set("seasonNumber", command.seasonNumber())
                        .set("episodeNumber", command.episodeNumber())
                        .set(FIELD_STATE, command.targetState())
                        .set(FIELD_SCHEDULED_AT, command.scheduledAt())
                        .set("durationSeconds", command.durationSeconds())
                        .set(FIELD_ENDS_AT, command.endsAt())
                        .set(FIELD_STATE_UPDATED_AT, command.stateUpdatedAt())
                        .set(FIELD_UPDATED_AT, command.updatedAt())
                        .set(FIELD_UPDATED_BY, command.updatedBy())
                        .inc(FIELD_VERSION, 1L);

        if (!command.newTransitions().isEmpty()) {
            update.push(FIELD_TRANSITION_HISTORY).each(command.newTransitions().toArray());
        }

        return Optional.ofNullable(
                mongoTemplate.findAndModify(
                        query, update, FindAndModifyOptions.options().returnNew(true), EpisodeWorkflowEntity.class));
    }

    public Optional<EpisodeWorkflowEntity> transitionScheduledToPlaying(String episodeId, Instant now) {
        Objects.requireNonNull(episodeId, "episodeId must not be null");
        Objects.requireNonNull(now, "now must not be null");
        Query query =
                Query.query(
                        Criteria.where(FIELD_EPISODE_ID)
                                .is(episodeId)
                                .and(FIELD_STATE)
                                .is(EpisodeWorkflowState.SCHEDULED)
                                .and(FIELD_SCHEDULED_AT)
                                .lte(now));
        StateTransitionRecord transition =
                new StateTransitionRecord(
                        EpisodeWorkflowState.SCHEDULED,
                        EpisodeWorkflowState.PLAYING,
                        now,
                        OBSERVER_ACTOR,
                        "Scheduled start time reached");
        return executeObserverTransition(query, transition, now);
    }

    public Optional<EpisodeWorkflowEntity> transitionPlayingToCompleted(String episodeId, Instant now) {
        Objects.requireNonNull(episodeId, "episodeId must not be null");
        Objects.requireNonNull(now, "now must not be null");
        Query query =
                Query.query(
                        Criteria.where(FIELD_EPISODE_ID)
                                .is(episodeId)
                                .and(FIELD_STATE)
                                .is(EpisodeWorkflowState.PLAYING)
                                .and(FIELD_ENDS_AT)
                                .lte(now));
        StateTransitionRecord transition =
                new StateTransitionRecord(
                        EpisodeWorkflowState.PLAYING,
                        EpisodeWorkflowState.COMPLETED,
                        now,
                        OBSERVER_ACTOR,
                        "Episode playback duration completed");
        return executeObserverTransition(query, transition, now);
    }

    private Optional<EpisodeWorkflowEntity> executeObserverTransition(
            Query query, StateTransitionRecord transition, Instant now) {
        Update update =
                new Update()
                        .set(FIELD_STATE, transition.toState())
                        .set(FIELD_STATE_UPDATED_AT, now)
                        .set(FIELD_UPDATED_AT, now)
                        .set(FIELD_UPDATED_BY, OBSERVER_ACTOR)
                        .inc(FIELD_VERSION, 1L)
                        .push(FIELD_TRANSITION_HISTORY, transition);

        return Optional.ofNullable(
                mongoTemplate.findAndModify(
                        query, update, FindAndModifyOptions.options().returnNew(true), EpisodeWorkflowEntity.class));
    }

    public record CrudUpdateCommand(
            String episodeId,
            EpisodeWorkflowState expectedState,
            Long expectedVersion,
            String seriesId,
            String title,
            Integer seasonNumber,
            Integer episodeNumber,
            EpisodeWorkflowState targetState,
            Instant scheduledAt,
            Long durationSeconds,
            Instant endsAt,
            Instant stateUpdatedAt,
            Instant updatedAt,
            String updatedBy,
            List<StateTransitionRecord> newTransitions) {

        public CrudUpdateCommand {
            Objects.requireNonNull(episodeId, "episodeId must not be null");
            Objects.requireNonNull(expectedState, "expectedState must not be null");
            Objects.requireNonNull(expectedVersion, "expectedVersion must not be null");
            Objects.requireNonNull(targetState, "targetState must not be null");
            Objects.requireNonNull(updatedAt, "updatedAt must not be null");
            Objects.requireNonNull(updatedBy, "updatedBy must not be null");
            newTransitions = List.copyOf(Objects.requireNonNullElse(newTransitions, List.of()));
        }
    }
}

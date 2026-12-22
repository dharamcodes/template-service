package com.example.app.workflow.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.app.common.BaseTestSetup;
import com.example.app.common.props.WorkflowObserverProps;
import com.example.app.workflow.constant.EpisodeWorkflowState;
import com.example.app.workflow.model.entity.EpisodeWorkflowEntity;
import com.example.app.workflow.model.entity.StateTransitionRecord;
import com.example.app.workflow.repository.EpisodeWorkflowRepository;
import com.example.app.workflow.service.EpisodeWorkflowTransitionExecutor.CrudUpdateCommand;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.IndexField;
import org.springframework.data.mongodb.core.index.IndexInfo;

@SpringBootTest
@AutoConfigureMockMvc
class EpisodeWorkflowTransitionExecutorTest extends BaseTestSetup {

    private static final Instant BASE_TIME = Instant.parse("2026-12-22T12:00:00Z");

    @Autowired private EpisodeWorkflowTransitionExecutor transitionExecutor;

    @Autowired private EpisodeWorkflowRepository repository;

    @Autowired private MongoTemplate mongoTemplate;

    @Autowired private Clock workflowClock;

    @Autowired private WorkflowObserverProps observerProps;

    @AfterEach
    void cleanUpEpisodes() {
        repository.deleteAll();
    }

    @Test
    @DisplayName("Config: WorkflowClock bean and WorkflowObserverProps bind test profile values")
    void shouldBindWorkflowConfigAndObserverProps() {
        assertThat(workflowClock.getZone().getId()).isEqualTo("Z");
        assertThat(observerProps.isEnabled()).isFalse();
        assertThat(observerProps.getPollIntervalMillis()).isEqualTo(100L);
        assertThat(observerProps.getBatchSize()).isEqualTo(100);
        assertThat(observerProps.getShutdownTimeoutMillis()).isEqualTo(2000L);
    }

    @Test
    @DisplayName("Indexes: All 4 ESR indexes exist on episode_workflows with expected key order and uniqueness")
    void shouldHaveAllFourEsrIndexesCreatedOnMongoCollection() {
        List<IndexInfo> indexes = mongoTemplate.indexOps("episode_workflows").getIndexInfo();

        assertIndex(indexes, "uniq_episode_workflow_episode_id", true, List.of("episodeId"));
        assertIndex(
                indexes, "idx_episode_workflow_series_state_sched", false, List.of("seriesId", "state", "scheduledAt"));
        assertIndex(indexes, "idx_episode_workflow_state_sched", false, List.of("state", "scheduledAt"));
        assertIndex(indexes, "idx_episode_workflow_state_ends", false, List.of("state", "endsAt"));
    }

    @Test
    @DisplayName("Unique Index: Inserting duplicate episodeId throws DuplicateKeyException")
    void shouldRejectDuplicateEpisodeIdViaUniqueIndex() {
        String episodeId = "ep-" + UUID.randomUUID();
        repository.save(buildEntity(episodeId, EpisodeWorkflowState.CREATED, null, null));

        EpisodeWorkflowEntity duplicate = buildEntity(episodeId, EpisodeWorkflowState.CREATED, null, null);
        assertThatThrownBy(() -> repository.save(duplicate)).isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    @DisplayName("applyCrudUpdate: Succeeds on matching state and version, increments version and appends transitions")
    void shouldApplyCrudUpdateWhenStateAndVersionMatch() {
        EpisodeWorkflowEntity saved =
                repository.save(buildEntity("ep-" + UUID.randomUUID(), EpisodeWorkflowState.CREATED, null, null));
        Instant scheduledAt = BASE_TIME.plusSeconds(300);
        Instant endsAt = scheduledAt.plusSeconds(1800);
        Instant updatedAt = BASE_TIME.plusSeconds(10);

        List<StateTransitionRecord> transitions =
                List.of(
                        new StateTransitionRecord(
                                EpisodeWorkflowState.CREATED,
                                EpisodeWorkflowState.WAITING,
                                updatedAt,
                                "creator-1",
                                "Metadata updated"),
                        new StateTransitionRecord(
                                EpisodeWorkflowState.WAITING,
                                EpisodeWorkflowState.SCHEDULED,
                                updatedAt,
                                "creator-1",
                                "Schedule assigned"));

        CrudUpdateCommand command =
                new CrudUpdateCommand(
                        saved.getEpisodeId(),
                        EpisodeWorkflowState.CREATED,
                        saved.getVersion(),
                        "series-updated",
                        "Updated Title",
                        2,
                        5,
                        EpisodeWorkflowState.SCHEDULED,
                        scheduledAt,
                        1800L,
                        endsAt,
                        updatedAt,
                        updatedAt,
                        "creator-1",
                        transitions);

        Optional<EpisodeWorkflowEntity> updatedOpt = transitionExecutor.applyCrudUpdate(command);

        assertThat(updatedOpt).isPresent();
        EpisodeWorkflowEntity updated = updatedOpt.orElseThrow();
        assertThat(updated.getState()).isEqualTo(EpisodeWorkflowState.SCHEDULED);
        assertThat(updated.getVersion()).isEqualTo(saved.getVersion() + 1L);
        assertThat(updated.getSeriesId()).isEqualTo("series-updated");
        assertThat(updated.getTitle()).isEqualTo("Updated Title");
        assertThat(updated.getSeasonNumber()).isEqualTo(2);
        assertThat(updated.getEpisodeNumber()).isEqualTo(5);
        assertThat(updated.getScheduledAt()).isEqualTo(scheduledAt);
        assertThat(updated.getDurationSeconds()).isEqualTo(1800L);
        assertThat(updated.getEndsAt()).isEqualTo(endsAt);
        assertThat(updated.getUpdatedBy()).isEqualTo("creator-1");
        assertThat(updated.getTransitionHistory()).hasSize(3);
        assertThat(updated.getTransitionHistory().getLast().toState()).isEqualTo(EpisodeWorkflowState.SCHEDULED);
    }

    @Test
    @DisplayName("applyCrudUpdate: Metadata-only update with null/empty transitions keeps history unchanged")
    void shouldApplyMetadataOnlyUpdateWithoutAppendingTransitions() {
        EpisodeWorkflowEntity saved =
                repository.save(buildEntity("ep-" + UUID.randomUUID(), EpisodeWorkflowState.WAITING, null, null));
        Instant updatedAt = BASE_TIME.plusSeconds(20);

        CrudUpdateCommand command =
                new CrudUpdateCommand(
                        saved.getEpisodeId(),
                        EpisodeWorkflowState.WAITING,
                        saved.getVersion(),
                        saved.getSeriesId(),
                        "Refined Title",
                        1,
                        1,
                        EpisodeWorkflowState.WAITING,
                        null,
                        null,
                        null,
                        saved.getStateUpdatedAt(),
                        updatedAt,
                        "editor-1",
                        null);

        Optional<EpisodeWorkflowEntity> updatedOpt = transitionExecutor.applyCrudUpdate(command);

        assertThat(updatedOpt).isPresent();
        EpisodeWorkflowEntity updated = updatedOpt.orElseThrow();
        assertThat(updated.getTitle()).isEqualTo("Refined Title");
        assertThat(updated.getVersion()).isEqualTo(saved.getVersion() + 1L);
        assertThat(updated.getTransitionHistory()).hasSize(1);
    }

    @Test
    @DisplayName("applyCrudUpdate: Returns empty when version or state predicate does not match")
    void shouldReturnEmptyOnVersionOrStateMismatch() {
        EpisodeWorkflowEntity saved =
                repository.save(buildEntity("ep-" + UUID.randomUUID(), EpisodeWorkflowState.WAITING, null, null));
        Instant updatedAt = BASE_TIME.plusSeconds(30);

        CrudUpdateCommand wrongVersion =
                new CrudUpdateCommand(
                        saved.getEpisodeId(),
                        EpisodeWorkflowState.WAITING,
                        saved.getVersion() + 99L,
                        saved.getSeriesId(),
                        "Stale Version Title",
                        1,
                        1,
                        EpisodeWorkflowState.WAITING,
                        null,
                        null,
                        null,
                        updatedAt,
                        updatedAt,
                        "editor-1",
                        List.of());

        CrudUpdateCommand wrongState =
                new CrudUpdateCommand(
                        saved.getEpisodeId(),
                        EpisodeWorkflowState.CREATED,
                        saved.getVersion(),
                        saved.getSeriesId(),
                        "Wrong State Title",
                        1,
                        1,
                        EpisodeWorkflowState.WAITING,
                        null,
                        null,
                        null,
                        updatedAt,
                        updatedAt,
                        "editor-1",
                        List.of());

        assertThat(transitionExecutor.applyCrudUpdate(wrongVersion)).isEmpty();
        assertThat(transitionExecutor.applyCrudUpdate(wrongState)).isEmpty();

        EpisodeWorkflowEntity reloaded = repository.findByEpisodeId(saved.getEpisodeId()).orElseThrow();
        assertThat(reloaded.getTitle()).isEqualTo(saved.getTitle());
        assertThat(reloaded.getVersion()).isEqualTo(saved.getVersion());
    }

    @Test
    @DisplayName("transitionScheduledToPlaying: Transitions due SCHEDULED episode and ignores future or non-SCHEDULED")
    void shouldTransitionDueScheduledToPlayingAtomically() {
        Instant scheduledAt = BASE_TIME.plusSeconds(60);
        EpisodeWorkflowEntity saved =
                repository.save(
                        buildEntity("ep-" + UUID.randomUUID(), EpisodeWorkflowState.SCHEDULED, scheduledAt, 120L));

        assertThat(transitionExecutor.transitionScheduledToPlaying(saved.getEpisodeId(), scheduledAt.minusSeconds(1)))
                .isEmpty();

        Optional<EpisodeWorkflowEntity> transitionedOpt =
                transitionExecutor.transitionScheduledToPlaying(saved.getEpisodeId(), scheduledAt);

        assertThat(transitionedOpt).isPresent();
        EpisodeWorkflowEntity playing = transitionedOpt.orElseThrow();
        assertThat(playing.getState()).isEqualTo(EpisodeWorkflowState.PLAYING);
        assertThat(playing.getStateUpdatedAt()).isEqualTo(scheduledAt);
        assertThat(playing.getUpdatedAt()).isEqualTo(scheduledAt);
        assertThat(playing.getUpdatedBy()).isEqualTo(EpisodeWorkflowTransitionExecutor.OBSERVER_ACTOR);
        assertThat(playing.getVersion()).isEqualTo(saved.getVersion() + 1L);
        assertThat(playing.getTransitionHistory()).hasSize(2);
        assertThat(playing.getTransitionHistory().getLast())
                .isEqualTo(
                        new StateTransitionRecord(
                                EpisodeWorkflowState.SCHEDULED,
                                EpisodeWorkflowState.PLAYING,
                                scheduledAt,
                                EpisodeWorkflowTransitionExecutor.OBSERVER_ACTOR,
                                "Scheduled start time reached"));

        assertThat(transitionExecutor.transitionScheduledToPlaying(saved.getEpisodeId(), scheduledAt.plusSeconds(5)))
                .isEmpty();
    }

    @Test
    @DisplayName("transitionPlayingToCompleted: Transitions due PLAYING episode and ignores future or non-PLAYING")
    void shouldTransitionDuePlayingToCompletedAtomically() {
        Instant scheduledAt = BASE_TIME;
        Instant endsAt = BASE_TIME.plusSeconds(120);
        EpisodeWorkflowEntity saved =
                repository.save(
                        buildEntity("ep-" + UUID.randomUUID(), EpisodeWorkflowState.PLAYING, scheduledAt, 120L));

        assertThat(transitionExecutor.transitionPlayingToCompleted(saved.getEpisodeId(), endsAt.minusSeconds(1)))
                .isEmpty();

        Optional<EpisodeWorkflowEntity> completedOpt =
                transitionExecutor.transitionPlayingToCompleted(saved.getEpisodeId(), endsAt);

        assertThat(completedOpt).isPresent();
        EpisodeWorkflowEntity completed = completedOpt.orElseThrow();
        assertThat(completed.getState()).isEqualTo(EpisodeWorkflowState.COMPLETED);
        assertThat(completed.getStateUpdatedAt()).isEqualTo(endsAt);
        assertThat(completed.getUpdatedAt()).isEqualTo(endsAt);
        assertThat(completed.getUpdatedBy()).isEqualTo(EpisodeWorkflowTransitionExecutor.OBSERVER_ACTOR);
        assertThat(completed.getVersion()).isEqualTo(saved.getVersion() + 1L);
        assertThat(completed.getTransitionHistory()).hasSize(2);
        assertThat(completed.getTransitionHistory().getLast())
                .isEqualTo(
                        new StateTransitionRecord(
                                EpisodeWorkflowState.PLAYING,
                                EpisodeWorkflowState.COMPLETED,
                                endsAt,
                                EpisodeWorkflowTransitionExecutor.OBSERVER_ACTOR,
                                "Episode playback duration completed"));

        assertThat(transitionExecutor.transitionPlayingToCompleted(saved.getEpisodeId(), endsAt.plusSeconds(5)))
                .isEmpty();
    }

    private EpisodeWorkflowEntity buildEntity(
            String episodeId, EpisodeWorkflowState state, Instant scheduledAt, Long durationSeconds) {
        Instant endsAt =
                scheduledAt != null && durationSeconds != null ? scheduledAt.plusSeconds(durationSeconds) : null;
        return EpisodeWorkflowEntity.builder()
                .episodeId(episodeId)
                .seriesId("series-01")
                .title("Pilot Episode")
                .seasonNumber(1)
                .episodeNumber(1)
                .state(state)
                .scheduledAt(scheduledAt)
                .durationSeconds(durationSeconds)
                .endsAt(endsAt)
                .stateUpdatedAt(BASE_TIME)
                .transitionHistory(
                        List.of(new StateTransitionRecord(null, state, BASE_TIME, "test-owner", "Initial test state")))
                .build();
    }

    private void assertIndex(
            List<IndexInfo> indexes, String expectedName, boolean expectedUnique, List<String> expectedKeys) {
        IndexInfo index =
                indexes.stream()
                        .filter(info -> expectedName.equals(info.getName()))
                        .findFirst()
                        .orElseThrow(() -> new AssertionError("Missing index: " + expectedName));
        assertThat(index.isUnique()).isEqualTo(expectedUnique);
        assertThat(index.getIndexFields().stream().map(IndexField::getKey).toList()).isEqualTo(expectedKeys);
    }
}

package com.example.app.workflow.observer;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.app.common.BaseTestSetup;
import com.example.app.common.props.WorkflowObserverProps;
import com.example.app.workflow.constant.EpisodeWorkflowState;
import com.example.app.workflow.model.entity.EpisodeWorkflowEntity;
import com.example.app.workflow.model.entity.StateTransitionRecord;
import com.example.app.workflow.repository.EpisodeWorkflowRepository;
import com.example.app.workflow.service.EpisodeWorkflowTransitionExecutor;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.mongodb.core.MongoTemplate;

@SpringBootTest
@AutoConfigureMockMvc
class EpisodeWorkflowObserverIT extends BaseTestSetup {

    @Autowired private MongoTemplate mongoTemplate;
    @Autowired private EpisodeWorkflowRepository repository;
    @Autowired private EpisodeWorkflowTransitionExecutor transitionExecutor;

    @AfterEach
    void cleanUpEpisodes() {
        repository.deleteAll();
    }

    @Test
    @DisplayName(
            "Observer IT: Deterministically transitions SCHEDULED->PLAYING->COMPLETED with injectable Clock (zero Thread.sleep)")
    void shouldTransitionScheduledToPlayingToCompletedDeterministically() {
        Instant t0 = Instant.parse("2026-12-22T20:00:00Z");
        Instant scheduledAt = t0.plusSeconds(10);
        Instant endsAt = scheduledAt.plusSeconds(30);
        MutableClock clock = new MutableClock(t0);
        EpisodeWorkflowSchedulerObserver observer = newObserver(clock);

        String episodeId = "obs-ep-" + UUID.randomUUID().toString().substring(0, 8);
        repository.save(scheduledEntity(episodeId, scheduledAt, 30L, t0));

        assertThat(observer.processDueTransitions()).isZero();
        assertThat(repository.findByEpisodeId(episodeId).orElseThrow().getState())
                .isEqualTo(EpisodeWorkflowState.SCHEDULED);

        clock.set(scheduledAt);
        assertThat(observer.processDueTransitions()).isEqualTo(1);
        EpisodeWorkflowEntity playing = repository.findByEpisodeId(episodeId).orElseThrow();
        assertThat(playing.getState()).isEqualTo(EpisodeWorkflowState.PLAYING);
        assertThat(playing.getUpdatedBy()).isEqualTo(EpisodeWorkflowTransitionExecutor.OBSERVER_ACTOR);
        assertThat(playing.getTransitionHistory()).hasSize(2);

        clock.set(endsAt.minusSeconds(1));
        assertThat(observer.processDueTransitions()).isZero();
        assertThat(repository.findByEpisodeId(episodeId).orElseThrow().getState())
                .isEqualTo(EpisodeWorkflowState.PLAYING);

        clock.set(endsAt);
        assertThat(observer.processDueTransitions()).isEqualTo(1);
        EpisodeWorkflowEntity completed = repository.findByEpisodeId(episodeId).orElseThrow();
        assertThat(completed.getState()).isEqualTo(EpisodeWorkflowState.COMPLETED);
        assertThat(completed.getUpdatedBy()).isEqualTo(EpisodeWorkflowTransitionExecutor.OBSERVER_ACTOR);
        assertThat(completed.getTransitionHistory()).hasSize(3);
    }

    @Test
    @DisplayName(
            "Observer IT: Startup catch-up transitions overdue SCHEDULED through PLAYING then COMPLETED without skipping states")
    void shouldCatchUpOverdueEpisodeWithoutSkippingPlayingState() {
        Instant t0 = Instant.parse("2026-12-22T10:00:00Z");
        Instant scheduledAt = t0.plusSeconds(5);
        Instant overdueNow = t0.plusSeconds(3600);
        MutableClock clock = new MutableClock(overdueNow);
        EpisodeWorkflowSchedulerObserver observer = newObserver(clock);

        String episodeId = "obs-catchup-" + UUID.randomUUID().toString().substring(0, 8);
        repository.save(scheduledEntity(episodeId, scheduledAt, 60L, t0));

        assertThat(observer.processDueTransitions()).isEqualTo(1);
        EpisodeWorkflowEntity afterTick1 = repository.findByEpisodeId(episodeId).orElseThrow();
        assertThat(afterTick1.getState()).isEqualTo(EpisodeWorkflowState.PLAYING);

        assertThat(observer.processDueTransitions()).isEqualTo(1);
        EpisodeWorkflowEntity afterTick2 = repository.findByEpisodeId(episodeId).orElseThrow();
        assertThat(afterTick2.getState()).isEqualTo(EpisodeWorkflowState.COMPLETED);
        assertThat(afterTick2.getTransitionHistory())
                .extracting(StateTransitionRecord::toState)
                .containsExactly(
                        EpisodeWorkflowState.SCHEDULED, EpisodeWorkflowState.PLAYING, EpisodeWorkflowState.COMPLETED);
    }

    private EpisodeWorkflowSchedulerObserver newObserver(Clock clock) {
        WorkflowObserverProps props = new WorkflowObserverProps();
        props.setEnabled(false);
        props.setBatchSize(100);
        return new EpisodeWorkflowSchedulerObserver(
                mongoTemplate, transitionExecutor, props, clock, new SimpleMeterRegistry());
    }

    private EpisodeWorkflowEntity scheduledEntity(
            String episodeId, Instant scheduledAt, Long durationSeconds, Instant createdAt) {
        EpisodeWorkflowEntity entity =
                EpisodeWorkflowEntity.builder()
                        .episodeId(episodeId)
                        .seriesId("series-obs")
                        .title("Observer Episode")
                        .seasonNumber(1)
                        .episodeNumber(1)
                        .state(EpisodeWorkflowState.SCHEDULED)
                        .scheduledAt(scheduledAt)
                        .durationSeconds(durationSeconds)
                        .endsAt(scheduledAt.plusSeconds(durationSeconds))
                        .stateUpdatedAt(createdAt)
                        .transitionHistory(
                                List.of(
                                        new StateTransitionRecord(
                                                EpisodeWorkflowState.WAITING,
                                                EpisodeWorkflowState.SCHEDULED,
                                                createdAt,
                                                "test-owner",
                                                "Scheduled for test")))
                        .build();
        entity.setCreatedBy("test-owner");
        entity.setCreatedAt(createdAt);
        entity.setUpdatedBy("test-owner");
        entity.setUpdatedAt(createdAt);
        return entity;
    }

    private static final class MutableClock extends Clock {
        private final AtomicReference<Instant> current;

        private MutableClock(Instant initial) {
            this.current = new AtomicReference<>(initial);
        }

        void set(Instant instant) {
            current.set(instant);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current.get();
        }
    }
}

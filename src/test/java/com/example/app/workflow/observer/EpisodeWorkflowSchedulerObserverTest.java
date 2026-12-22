package com.example.app.workflow.observer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.example.app.common.props.WorkflowObserverProps;
import com.example.app.workflow.constant.EpisodeWorkflowState;
import com.example.app.workflow.model.entity.EpisodeWorkflowEntity;
import com.example.app.workflow.service.EpisodeWorkflowTransitionExecutor;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

@ExtendWith(MockitoExtension.class)
class EpisodeWorkflowSchedulerObserverTest {

    private static final Instant NOW = Instant.parse("2026-12-22T18:00:00Z");

    @Mock private MongoTemplate mongoTemplate;
    @Mock private EpisodeWorkflowTransitionExecutor transitionExecutor;

    private WorkflowObserverProps props;
    private SimpleMeterRegistry meterRegistry;
    private EpisodeWorkflowSchedulerObserver observer;

    @BeforeEach
    void setUp() {
        props = new WorkflowObserverProps();
        props.setEnabled(true);
        props.setPollIntervalMillis(5000L);
        props.setBatchSize(50);
        props.setShutdownTimeoutMillis(2000L);
        meterRegistry = new SimpleMeterRegistry();
        Clock fixedClock = Clock.fixed(NOW, ZoneOffset.UTC);
        observer =
                new EpisodeWorkflowSchedulerObserver(
                        mongoTemplate, transitionExecutor, props, fixedClock, meterRegistry);
    }

    @Test
    @DisplayName("processDueTransitions: Executes due SCHEDULED->PLAYING and PLAYING->COMPLETED and records metrics")
    void shouldProcessDueTransitionsAndRecordMetrics() {
        EpisodeWorkflowEntity schedEntity = EpisodeWorkflowEntity.builder().episodeId("ep-sched").build();
        EpisodeWorkflowEntity playEntity = EpisodeWorkflowEntity.builder().episodeId("ep-play").build();
        when(mongoTemplate.find(any(Query.class), eq(EpisodeWorkflowEntity.class)))
                .thenReturn(List.of(schedEntity))
                .thenReturn(List.of(playEntity));
        when(transitionExecutor.transitionScheduledToPlaying("ep-sched", NOW))
                .thenReturn(Optional.of(EpisodeWorkflowEntity.builder().state(EpisodeWorkflowState.PLAYING).build()));
        when(transitionExecutor.transitionPlayingToCompleted("ep-play", NOW))
                .thenReturn(Optional.of(EpisodeWorkflowEntity.builder().state(EpisodeWorkflowState.COMPLETED).build()));

        int count = observer.processDueTransitions();

        assertThat(count).isEqualTo(2);
        assertThat(
                        meterRegistry
                                .counter(
                                        "workflow.transitions.total",
                                        "from",
                                        "SCHEDULED",
                                        "to",
                                        "PLAYING",
                                        "source",
                                        "observer")
                                .count())
                .isEqualTo(1.0);
        assertThat(
                        meterRegistry
                                .counter(
                                        "workflow.transitions.total",
                                        "from",
                                        "PLAYING",
                                        "to",
                                        "COMPLETED",
                                        "source",
                                        "observer")
                                .count())
                .isEqualTo(1.0);
        assertThat(meterRegistry.timer("workflow.observer.tick.duration").count()).isEqualTo(1L);
    }

    @Test
    @DisplayName("processDueTransitions: Isolates per-item transition errors and skips raced empty results")
    void shouldIsolatePerItemErrorsAndSkipRacedEpisodes() {
        EpisodeWorkflowEntity failing = EpisodeWorkflowEntity.builder().episodeId("ep-fail").build();
        EpisodeWorkflowEntity raced = EpisodeWorkflowEntity.builder().episodeId("ep-raced").build();
        EpisodeWorkflowEntity healthy = EpisodeWorkflowEntity.builder().episodeId("ep-ok").build();

        when(mongoTemplate.find(any(Query.class), eq(EpisodeWorkflowEntity.class)))
                .thenReturn(List.of(failing, raced, healthy))
                .thenReturn(List.of());
        when(transitionExecutor.transitionScheduledToPlaying("ep-fail", NOW))
                .thenThrow(new IllegalStateException("Transient Mongo timeout"));
        when(transitionExecutor.transitionScheduledToPlaying("ep-raced", NOW)).thenReturn(Optional.empty());
        when(transitionExecutor.transitionScheduledToPlaying("ep-ok", NOW))
                .thenReturn(Optional.of(EpisodeWorkflowEntity.builder().state(EpisodeWorkflowState.PLAYING).build()));

        int count = observer.processDueTransitions();

        assertThat(count).isEqualTo(1);
        assertThat(meterRegistry.counter("workflow.observer.errors.total", "stage", "transition").count())
                .isEqualTo(1.0);
    }

    @Test
    @DisplayName(
            "SmartLifecycle: Disabled observer does not start; enabled observer starts, wakes, handles poll errors, and stops cleanly")
    void shouldManageSmartLifecycleAndWakeupWithoutThreadSleep() throws Exception {
        props.setEnabled(false);
        observer.start();
        assertThat(observer.isRunning()).isFalse();
        assertThat(observer.getPhase()).isEqualTo(Integer.MAX_VALUE - 1);

        props.setEnabled(true);
        CountDownLatch pollErrorObserved = new CountDownLatch(1);
        CountDownLatch wokenTickObserved = new CountDownLatch(2);
        when(mongoTemplate.find(any(Query.class), eq(EpisodeWorkflowEntity.class)))
                .thenAnswer(inv -> {
                    wokenTickObserved.countDown();
                    if (pollErrorObserved.getCount() > 0) {
                        pollErrorObserved.countDown();
                        throw new RuntimeException("Simulated poll error");
                    }
                    return List.of();
                });

        observer.start();
        assertThat(observer.isRunning()).isTrue();
        assertThat(pollErrorObserved.await(5, TimeUnit.SECONDS)).isTrue();

        observer.notifyScheduleUpdated();
        assertThat(wokenTickObserved.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(meterRegistry.counter("workflow.observer.errors.total", "stage", "poll").count())
                .isGreaterThanOrEqualTo(1.0);

        observer.stop();
        assertThat(observer.isRunning()).isFalse();
        observer.stop();
        assertThat(observer.isRunning()).isFalse();
    }
}

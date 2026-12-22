package com.example.app.workflow.observer;

import com.example.app.common.props.WorkflowObserverProps;
import com.example.app.security.helper.IdentityContextUtils;
import com.example.app.workflow.constant.EpisodeWorkflowState;
import com.example.app.workflow.model.entity.EpisodeWorkflowEntity;
import com.example.app.workflow.service.EpisodeWorkflowTransitionExecutor;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.SmartLifecycle;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class EpisodeWorkflowSchedulerObserver implements SmartLifecycle {

    private static final String METRIC_TRANSITIONS = "workflow.transitions.total";
    private static final String METRIC_ERRORS = "workflow.observer.errors.total";
    private static final String METRIC_TICK_DURATION = "workflow.observer.tick.duration";
    private static final String SOURCE_OBSERVER = "observer";
    private static final int MIN_BATCH_SIZE = 1;
    private static final int MAX_BATCH_SIZE = 100;

    private final MongoTemplate mongoTemplate;
    private final EpisodeWorkflowTransitionExecutor transitionExecutor;
    private final WorkflowObserverProps props;
    private final Clock clock;
    private final MeterRegistry meterRegistry;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private final Semaphore wakeupSignal = new Semaphore(0);
    private volatile Thread coordinatorThread;

    @Override
    public void start() {
        if (!props.isEnabled()) {
            log.info("Episode workflow observer is disabled by configuration");
            return;
        }
        if (running.compareAndSet(false, true)) {
            coordinatorThread = Thread.ofVirtual().name("episode-workflow-observer").start(this::runLoop);
            log.info(
                    "Started episode workflow virtual-thread observer (pollIntervalMillis={}, batchSize={})",
                    props.getPollIntervalMillis(),
                    props.getBatchSize());
        }
    }

    @Override
    public void stop() {
        if (!running.compareAndSet(true, false)) {
            return;
        }
        wakeupSignal.release();
        Thread thread = coordinatorThread;
        if (thread != null) {
            thread.interrupt();
            try {
                thread.join(Duration.ofMillis(props.getShutdownTimeoutMillis()));
            } catch (InterruptedException _) {
                Thread.currentThread().interrupt();
            }
            coordinatorThread = null;
        }
        log.info("Stopped episode workflow virtual-thread observer");
    }

    @Override
    public boolean isRunning() {
        return running.get();
    }

    @Override
    public int getPhase() {
        return Integer.MAX_VALUE - 1;
    }

    public void notifyScheduleUpdated() {
        if (running.get() && wakeupSignal.availablePermits() == 0) {
            wakeupSignal.release();
        }
    }

    public int processDueTransitions() {
        Timer.Sample sample = Timer.start(meterRegistry);
        try {
            Instant now = Instant.now(clock);
            int batchSize = Math.clamp(props.getBatchSize(), MIN_BATCH_SIZE, MAX_BATCH_SIZE);
            List<String> dueScheduled =
                    findDueEpisodeIds(EpisodeWorkflowState.SCHEDULED, "scheduledAt", now, batchSize);
            List<String> duePlaying = findDueEpisodeIds(EpisodeWorkflowState.PLAYING, "endsAt", now, batchSize);

            int startedCount = executeBatch(dueScheduled, id -> executeScheduledToPlaying(id, now));
            int completedCount = executeBatch(duePlaying, id -> executePlayingToCompleted(id, now));
            return startedCount + completedCount;
        } finally {
            sample.stop(meterRegistry.timer(METRIC_TICK_DURATION));
        }
    }

    private void runLoop() {
        while (running.get() && !Thread.currentThread().isInterrupted()) {
            try {
                processDueTransitions();
            } catch (Exception ex) {
                meterRegistry.counter(METRIC_ERRORS, "stage", "poll").increment();
                log.error("Observer poll tick failed: {}", IdentityContextUtils.sanitizeForLog(ex.getMessage()), ex);
            }
            try {
                wakeupSignal.tryAcquire(props.getPollIntervalMillis(), TimeUnit.MILLISECONDS);
            } catch (InterruptedException _) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }

    private List<String> findDueEpisodeIds(EpisodeWorkflowState state, String timeField, Instant now, int batchSize) {
        Query query =
                Query.query(Criteria.where("state").is(state).and(timeField).lte(now))
                        .with(Sort.by(Sort.Direction.ASC, timeField))
                        .limit(batchSize);
        query.fields().include("episodeId");
        return mongoTemplate.find(query, EpisodeWorkflowEntity.class).stream()
                .map(EpisodeWorkflowEntity::getEpisodeId)
                .toList();
    }

    private int executeBatch(List<String> episodeIds, Predicate<String> transitionAction) {
        if (episodeIds.isEmpty()) {
            return 0;
        }
        AtomicInteger transitioned = new AtomicInteger(0);
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (String episodeId : episodeIds) {
                executor.submit(() -> {
                    try {
                        if (transitionAction.test(episodeId)) {
                            transitioned.incrementAndGet();
                        }
                    } catch (Exception ex) {
                        meterRegistry.counter(METRIC_ERRORS, "stage", "transition").increment();
                        log.error(
                                "Failed observer transition for episodeId='{}': {}",
                                IdentityContextUtils.sanitizeForLog(episodeId),
                                IdentityContextUtils.sanitizeForLog(ex.getMessage()),
                                ex);
                    }
                });
            }
        }
        return transitioned.get();
    }

    private boolean executeScheduledToPlaying(String episodeId, Instant now) {
        boolean transitioned = transitionExecutor.transitionScheduledToPlaying(episodeId, now).isPresent();
        if (transitioned) {
            recordTransition(EpisodeWorkflowState.SCHEDULED, EpisodeWorkflowState.PLAYING);
        }
        return transitioned;
    }

    private boolean executePlayingToCompleted(String episodeId, Instant now) {
        boolean transitioned = transitionExecutor.transitionPlayingToCompleted(episodeId, now).isPresent();
        if (transitioned) {
            recordTransition(EpisodeWorkflowState.PLAYING, EpisodeWorkflowState.COMPLETED);
        }
        return transitioned;
    }

    private void recordTransition(EpisodeWorkflowState from, EpisodeWorkflowState to) {
        meterRegistry
                .counter(METRIC_TRANSITIONS, "from", from.name(), "to", to.name(), "source", SOURCE_OBSERVER)
                .increment();
    }
}

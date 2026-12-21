package com.example.app.workflow.domain;

import com.example.app.exception.AppException;
import com.example.app.exception.constant.ErrorType;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Component;

/** Pure stateless evaluator deriving workflow state, substate, and scheduled midpoint from UTC timestamps. */
@Component
public class WorkflowStateEvaluator {

    public static final Duration MIN_WINDOW_DURATION = Duration.ofSeconds(2);

    /**
     * Validates that {@code [startTime, endTime]} spans at least {@link #MIN_WINDOW_DURATION} and returns the
     * millisecond-truncated scheduled midpoint.
     */
    public Instant computeMidpoint(Instant startTime, Instant endTime) {
        if (startTime == null || endTime == null) {
            throw new AppException(ErrorType.VALIDATION_FAILED, "Workflow startTime and endTime must not be null");
        }
        Duration duration = Duration.between(startTime, endTime);
        if (duration.compareTo(MIN_WINDOW_DURATION) < 0) {
            throw new AppException(
                    ErrorType.VALIDATION_FAILED,
                    "Workflow duration must be at least " + MIN_WINDOW_DURATION.toSeconds() + " seconds");
        }
        return startTime.plus(duration.dividedBy(2)).truncatedTo(ChronoUnit.MILLIS);
    }

    /**
     * Derives the workflow's {@link WorkflowState}, {@link WorkflowSubstate}, and scheduled {@code midpoint} at {@code
     * now}. Early explicit start retains the scheduled midpoint so the workflow stays in {@code FIRST_HALF} until
     * {@code midpoint}.
     */
    public WorkflowStateEvaluation evaluate(
            Instant startTime, Instant endTime, Instant actualStartedAt, Instant actualEndedAt, Instant now) {
        if (now == null) {
            throw new AppException(ErrorType.VALIDATION_FAILED, "Evaluation instant must not be null");
        }
        Instant midpoint = computeMidpoint(startTime, endTime);
        if (actualEndedAt != null || !now.isBefore(endTime)) {
            return new WorkflowStateEvaluation(WorkflowState.ENDED, null, midpoint);
        }
        if (actualStartedAt != null || !now.isBefore(startTime)) {
            WorkflowSubstate substate =
                    now.isBefore(midpoint) ? WorkflowSubstate.FIRST_HALF : WorkflowSubstate.SECOND_HALF;
            return new WorkflowStateEvaluation(WorkflowState.STARTED, substate, midpoint);
        }
        return new WorkflowStateEvaluation(WorkflowState.SCHEDULED, null, midpoint);
    }
}

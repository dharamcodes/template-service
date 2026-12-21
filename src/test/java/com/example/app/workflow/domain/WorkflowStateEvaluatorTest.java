package com.example.app.workflow.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.app.exception.AppException;
import com.example.app.exception.constant.ErrorType;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class WorkflowStateEvaluatorTest {

    private final WorkflowStateEvaluator evaluator = new WorkflowStateEvaluator();

    private static final Instant START = Instant.parse("2026-12-21T10:00:00.000Z");
    private static final Instant MIDPOINT = Instant.parse("2026-12-21T10:05:00.000Z");
    private static final Instant END = Instant.parse("2026-12-21T10:10:00.000Z");

    @Test
    @DisplayName("BVA: Transitions deterministically across startTime, midpoint, and endTime boundaries")
    void shouldEvaluateExactWindowBoundaries() {
        WorkflowStateEvaluation beforeStart = evaluator.evaluate(START, END, null, null, START.minusMillis(1));
        assertThat(beforeStart).isEqualTo(new WorkflowStateEvaluation(WorkflowState.SCHEDULED, null, MIDPOINT));

        WorkflowStateEvaluation atStart = evaluator.evaluate(START, END, null, null, START);
        assertThat(atStart)
                .isEqualTo(new WorkflowStateEvaluation(WorkflowState.STARTED, WorkflowSubstate.FIRST_HALF, MIDPOINT));

        WorkflowStateEvaluation beforeMidpoint = evaluator.evaluate(START, END, null, null, MIDPOINT.minusMillis(1));
        assertThat(beforeMidpoint)
                .isEqualTo(new WorkflowStateEvaluation(WorkflowState.STARTED, WorkflowSubstate.FIRST_HALF, MIDPOINT));

        WorkflowStateEvaluation atMidpoint = evaluator.evaluate(START, END, null, null, MIDPOINT);
        assertThat(atMidpoint)
                .isEqualTo(new WorkflowStateEvaluation(WorkflowState.STARTED, WorkflowSubstate.SECOND_HALF, MIDPOINT));

        WorkflowStateEvaluation beforeEnd = evaluator.evaluate(START, END, null, null, END.minusMillis(1));
        assertThat(beforeEnd)
                .isEqualTo(new WorkflowStateEvaluation(WorkflowState.STARTED, WorkflowSubstate.SECOND_HALF, MIDPOINT));

        WorkflowStateEvaluation atEnd = evaluator.evaluate(START, END, null, null, END);
        assertThat(atEnd).isEqualTo(new WorkflowStateEvaluation(WorkflowState.ENDED, null, MIDPOINT));

        WorkflowStateEvaluation afterEnd = evaluator.evaluate(START, END, null, null, END.plusMillis(1));
        assertThat(afterEnd).isEqualTo(new WorkflowStateEvaluation(WorkflowState.ENDED, null, MIDPOINT));
    }

    @Test
    @DisplayName("G1-D2: Early explicit start retains scheduled midpoint and stays FIRST_HALF until midpoint")
    void shouldRetainScheduledMidpointOnEarlyStart() {
        Instant earlyStart = START.minusSeconds(120);

        WorkflowStateEvaluation beforeScheduledStart =
                evaluator.evaluate(START, END, earlyStart, null, START.minusSeconds(60));
        assertThat(beforeScheduledStart)
                .isEqualTo(new WorkflowStateEvaluation(WorkflowState.STARTED, WorkflowSubstate.FIRST_HALF, MIDPOINT));

        WorkflowStateEvaluation justBeforeMidpoint =
                evaluator.evaluate(START, END, earlyStart, null, MIDPOINT.minusMillis(1));
        assertThat(justBeforeMidpoint)
                .isEqualTo(new WorkflowStateEvaluation(WorkflowState.STARTED, WorkflowSubstate.FIRST_HALF, MIDPOINT));

        WorkflowStateEvaluation atMidpoint = evaluator.evaluate(START, END, earlyStart, null, MIDPOINT);
        assertThat(atMidpoint)
                .isEqualTo(new WorkflowStateEvaluation(WorkflowState.STARTED, WorkflowSubstate.SECOND_HALF, MIDPOINT));
    }

    @Test
    @DisplayName("Explicit end overrides both SCHEDULED and STARTED states with null substate")
    void shouldOverrideScheduledAndStartedWhenExplicitlyEnded() {
        Instant earlyEnd = START.minusSeconds(30);
        WorkflowStateEvaluation endedFromScheduled =
                evaluator.evaluate(START, END, null, earlyEnd, START.minusSeconds(10));
        assertThat(endedFromScheduled).isEqualTo(new WorkflowStateEvaluation(WorkflowState.ENDED, null, MIDPOINT));

        Instant midEnd = START.plusSeconds(60);
        WorkflowStateEvaluation endedFromStarted = evaluator.evaluate(START, END, START, midEnd, START.plusSeconds(90));
        assertThat(endedFromStarted).isEqualTo(new WorkflowStateEvaluation(WorkflowState.ENDED, null, MIDPOINT));
    }

    @Test
    @DisplayName("Midpoint handles minimum 2s window, odd-second duration, and odd-millisecond truncation")
    void shouldComputeMidpointForMinOddSecondAndOddMillisecondWindows() {
        Instant minEnd = START.plusMillis(2000);
        assertThat(evaluator.computeMidpoint(START, minEnd)).isEqualTo(START.plusMillis(1000));

        Instant oddSecondEnd = START.plusSeconds(3);
        assertThat(evaluator.computeMidpoint(START, oddSecondEnd)).isEqualTo(START.plusMillis(1500));

        Instant oddMillisEnd = START.plusMillis(2001);
        assertThat(evaluator.computeMidpoint(START, oddMillisEnd)).isEqualTo(START.plusMillis(1000));
    }

    @Test
    @DisplayName("Rejects windows shorter than 2s and null timestamps with VALIDATION_FAILED")
    void shouldRejectInvalidWindowsAndNullTimestamps() {
        assertThatThrownBy(() -> evaluator.computeMidpoint(START, START.plusMillis(1999)))
                .isInstanceOf(AppException.class)
                .extracting("errorType")
                .isEqualTo(ErrorType.VALIDATION_FAILED);

        assertThatThrownBy(() -> evaluator.computeMidpoint(START, START))
                .isInstanceOf(AppException.class)
                .extracting("errorType")
                .isEqualTo(ErrorType.VALIDATION_FAILED);

        assertThatThrownBy(() -> evaluator.computeMidpoint(END, START))
                .isInstanceOf(AppException.class)
                .extracting("errorType")
                .isEqualTo(ErrorType.VALIDATION_FAILED);

        assertThatThrownBy(() -> evaluator.computeMidpoint(null, END))
                .isInstanceOf(AppException.class)
                .extracting("errorType")
                .isEqualTo(ErrorType.VALIDATION_FAILED);

        assertThatThrownBy(() -> evaluator.computeMidpoint(START, null))
                .isInstanceOf(AppException.class)
                .extracting("errorType")
                .isEqualTo(ErrorType.VALIDATION_FAILED);

        assertThatThrownBy(() -> evaluator.evaluate(START, END, null, null, null))
                .isInstanceOf(AppException.class)
                .extracting("errorType")
                .isEqualTo(ErrorType.VALIDATION_FAILED);
    }
}

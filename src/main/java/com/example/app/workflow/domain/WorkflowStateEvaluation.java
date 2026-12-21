package com.example.app.workflow.domain;

import java.time.Instant;

/** Immutable result of evaluating a workflow's lifecycle state at a point in time. */
public record WorkflowStateEvaluation(WorkflowState state, WorkflowSubstate substate, Instant midpoint) {}

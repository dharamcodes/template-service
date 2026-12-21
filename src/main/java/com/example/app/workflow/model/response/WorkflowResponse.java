package com.example.app.workflow.model.response;

import com.example.app.workflow.domain.WorkflowState;
import com.example.app.workflow.domain.WorkflowSubstate;
import java.time.Instant;

/** Immutable API response representing a workflow with live-derived state, substate, and midpoint. */
public record WorkflowResponse(
        String identifier,
        String ownerUsername,
        String name,
        String description,
        Instant startTime,
        Instant endTime,
        Instant midpoint,
        Instant actualStartedAt,
        Instant actualEndedAt,
        WorkflowState state,
        WorkflowSubstate substate,
        boolean isActive,
        Instant createdAt,
        Instant updatedAt) {}

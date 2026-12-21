package com.example.app.workflow.domain;

import java.time.Instant;

/** Immutable cached projection of persisted workflow fields; state and substate are derived live on read. */
public record WorkflowSnapshot(
        String identifier,
        String ownerUsername,
        String name,
        String description,
        Instant startTime,
        Instant endTime,
        Instant actualStartedAt,
        Instant actualEndedAt,
        boolean active,
        Instant createdAt,
        Instant updatedAt,
        String createdBy,
        String updatedBy) {}

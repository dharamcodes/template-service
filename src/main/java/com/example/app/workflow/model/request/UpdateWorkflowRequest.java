package com.example.app.workflow.model.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;

/** Immutable request payload to update an existing active workflow. */
public record UpdateWorkflowRequest(
        @NotBlank(message = "Workflow name cannot be blank")
                @Size(max = 120, message = "Workflow name must not exceed 120 characters")
                String name,
        @Size(max = 1000, message = "Workflow description must not exceed 1000 characters") String description,
        @NotNull(message = "Workflow startTime cannot be null") Instant startTime,
        @NotNull(message = "Workflow endTime cannot be null") Instant endTime) {}

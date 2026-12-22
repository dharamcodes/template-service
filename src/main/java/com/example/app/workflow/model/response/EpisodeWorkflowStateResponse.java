package com.example.app.workflow.model.response;

import com.example.app.workflow.constant.EpisodeWorkflowState;
import java.time.Instant;

public record EpisodeWorkflowStateResponse(
        String episodeId,
        EpisodeWorkflowState state,
        Instant scheduledAt,
        Long durationSeconds,
        Instant endsAt,
        Instant stateUpdatedAt,
        Instant serverTime,
        Long version) {}

package com.example.app.workflow.model.response;

import com.example.app.workflow.constant.EpisodeWorkflowState;
import com.example.app.workflow.model.entity.StateTransitionRecord;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

public record EpisodeWorkflowResponse(
        String episodeId,
        String seriesId,
        String title,
        Integer seasonNumber,
        Integer episodeNumber,
        EpisodeWorkflowState state,
        Instant scheduledAt,
        Long durationSeconds,
        Instant endsAt,
        Instant stateUpdatedAt,
        List<StateTransitionRecord> transitionHistory,
        Long version,
        String createdBy,
        Instant createdAt,
        String updatedBy,
        Instant updatedAt) {

    public EpisodeWorkflowResponse {
        transitionHistory = List.copyOf(Objects.requireNonNullElse(transitionHistory, List.of()));
    }
}

package com.example.app.workflow.model.response;

import java.util.List;
import java.util.Objects;

public record EpisodeWorkflowPageResponse(
        List<EpisodeWorkflowResponse> items, int page, int size, long totalElements, int totalPages) {

    public EpisodeWorkflowPageResponse {
        items = List.copyOf(Objects.requireNonNullElse(items, List.of()));
    }
}

package com.example.app.workflow.model.response;

import java.util.List;

/** Immutable paginated response envelope for owner-scoped workflow listings. */
public record WorkflowPageResponse(
        List<WorkflowResponse> items, int page, int size, long totalElements, int totalPages) {

    public WorkflowPageResponse {
        items = items == null ? List.of() : List.copyOf(items);
    }
}

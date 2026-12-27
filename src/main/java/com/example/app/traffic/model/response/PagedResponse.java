package com.example.app.traffic.model.response;

import java.util.List;
import org.springframework.data.domain.Page;

/** Immutable paginated envelope guaranteeing defensive list copying. */
public record PagedResponse<T>(List<T> items, int page, int size, long totalElements, int totalPages) {

    public PagedResponse {
        items = items == null ? List.of() : List.copyOf(items);
    }

    public static <T> PagedResponse<T> from(Page<T> springPage) {
        return new PagedResponse<>(
                springPage.getContent(),
                springPage.getNumber(),
                springPage.getSize(),
                springPage.getTotalElements(),
                springPage.getTotalPages());
    }
}

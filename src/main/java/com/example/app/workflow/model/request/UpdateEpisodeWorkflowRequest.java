package com.example.app.workflow.model.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public record UpdateEpisodeWorkflowRequest(
        @Size(min = 1, max = 128) @Pattern(regexp = "^[A-Za-z0-9._:-]+$") String seriesId,
        @Size(min = 1, max = 200) String title,
        @Min(1) @Max(1000) Integer seasonNumber,
        @Min(1) @Max(10000) Integer episodeNumber,
        Instant scheduledAt,
        @Min(1) @Max(86400) Long durationSeconds) {}

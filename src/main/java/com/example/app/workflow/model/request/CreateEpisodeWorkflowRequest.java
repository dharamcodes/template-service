package com.example.app.workflow.model.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateEpisodeWorkflowRequest(
        @NotBlank @Size(min = 1, max = 128) @Pattern(regexp = "^[A-Za-z0-9._:-]+$") String episodeId,
        @NotBlank @Size(min = 1, max = 128) @Pattern(regexp = "^[A-Za-z0-9._:-]+$") String seriesId,
        @NotBlank @Size(min = 1, max = 200) String title,
        @NotNull @Min(1) @Max(1000) Integer seasonNumber,
        @NotNull @Min(1) @Max(10000) Integer episodeNumber) {}

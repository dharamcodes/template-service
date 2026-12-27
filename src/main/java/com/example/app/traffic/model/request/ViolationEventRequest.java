package com.example.app.traffic.model.request;

import com.example.app.traffic.constant.SignalPhase;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;

/** Roadside device telemetry event evaluated against active bound violation rules. */
public record ViolationEventRequest(
        @NotBlank @Size(max = 64) String eventId,
        @NotBlank @Pattern(regexp = "^[A-Za-z0-9][A-Za-z0-9_-]{1,62}$") String deviceCode,
        @NotBlank @Pattern(regexp = "^[A-Za-z0-9-]{2,16}$") String licensePlate,
        @NotNull Instant occurredAt,
        @Min(0) @Max(400) Integer observedSpeedKmh,
        SignalPhase signalPhase,
        @Min(0) @Max(600000) Integer redElapsedMillis) {}

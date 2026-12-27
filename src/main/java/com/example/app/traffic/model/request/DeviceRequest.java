package com.example.app.traffic.model.request;

import com.example.app.traffic.constant.DeviceStatus;
import com.example.app.traffic.constant.DeviceType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Set;

/** Request payload to register or update a traffic enforcement device within a tenant. */
public record DeviceRequest(
        @NotBlank @Pattern(regexp = "^[A-Za-z0-9][A-Za-z0-9_-]{1,62}$") String deviceCode,
        @NotNull DeviceType deviceType,
        @NotBlank @Size(max = 160) String location,
        DeviceStatus status,
        @Size(max = 32) Set<@NotBlank String> boundRuleCodes) {}

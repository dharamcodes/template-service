package com.example.app.traffic.model.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Set;

/** Request payload to atomically replace M:N rule bindings on a device within the same tenant. */
public record DeviceRuleBindRequest(@NotNull @Size(max = 32) Set<@NotBlank String> ruleCodes) {}

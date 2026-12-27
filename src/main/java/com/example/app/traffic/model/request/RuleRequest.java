package com.example.app.traffic.model.request;

import com.example.app.traffic.constant.RuleType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** Request payload to create or update a reusable violation rule within a tenant. */
public record RuleRequest(
        @NotBlank @Pattern(regexp = "^[A-Za-z0-9][A-Za-z0-9_-]{1,62}$") String ruleCode,
        @NotBlank @Size(max = 120) String name,
        @NotNull RuleType ruleType,
        @Min(1) @Max(300) Integer maxSpeedKmh,
        @Min(0) @Max(50) Integer graceKmh,
        @Min(0) @Max(60000) Integer minRedDurationMillis,
        @NotNull @DecimalMin("0.01") @Digits(integer = 8, fraction = 2) BigDecimal fineAmount,
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$") String currency,
        Boolean active) {}

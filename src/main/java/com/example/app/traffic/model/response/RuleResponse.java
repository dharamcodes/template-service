package com.example.app.traffic.model.response;

import com.example.app.traffic.constant.RuleType;
import java.math.BigDecimal;
import java.time.Instant;

/** Immutable representation of a persisted traffic violation rule. */
public record RuleResponse(
        String tenantId,
        String ruleCode,
        String name,
        RuleType ruleType,
        Integer maxSpeedKmh,
        Integer graceKmh,
        Integer minRedDurationMillis,
        BigDecimal fineAmount,
        String currency,
        boolean active,
        Instant updatedAt) {}

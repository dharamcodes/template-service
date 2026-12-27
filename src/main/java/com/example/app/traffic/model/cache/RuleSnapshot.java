package com.example.app.traffic.model.cache;

import com.example.app.traffic.constant.RuleType;
import java.math.BigDecimal;

/** Immutable cached rule parameters safe for lock-free multi-threaded evaluation. */
public record RuleSnapshot(
        String ruleId,
        String ruleCode,
        String name,
        RuleType ruleType,
        Integer maxSpeedKmh,
        Integer graceKmh,
        Integer minRedDurationMillis,
        BigDecimal fineAmount,
        String currency,
        boolean active) {}

package com.example.app.traffic.model.entity;

import com.example.app.traffic.constant.RuleType;
import java.math.BigDecimal;

/** Immutable snapshot of a single triggered rule violation embedded within a persisted ticket. */
public record TriggeredRuleViolation(
        String ruleCode, String ruleName, RuleType ruleType, BigDecimal fineAmount, String detail) {}

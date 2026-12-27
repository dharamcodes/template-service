package com.example.app.traffic.model.cache;

import com.example.app.traffic.constant.DeviceStatus;
import com.example.app.traffic.constant.DeviceType;
import java.util.List;

/** Immutable cached device metadata and active bound rules sorted by {@code ruleCode}. */
public record DeviceRuleSnapshot(
        String tenantId,
        String deviceId,
        String deviceCode,
        DeviceType deviceType,
        String location,
        DeviceStatus status,
        List<RuleSnapshot> activeRules) {

    public DeviceRuleSnapshot {
        activeRules = activeRules == null ? List.of() : List.copyOf(activeRules);
    }
}

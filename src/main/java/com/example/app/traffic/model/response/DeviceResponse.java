package com.example.app.traffic.model.response;

import com.example.app.traffic.constant.DeviceStatus;
import com.example.app.traffic.constant.DeviceType;
import java.time.Instant;
import java.util.List;

/** Immutable representation of a traffic enforcement device and its bound reusable rule codes. */
public record DeviceResponse(
        String tenantId,
        String deviceCode,
        DeviceType deviceType,
        String location,
        DeviceStatus status,
        List<String> boundRuleCodes,
        Instant updatedAt) {

    public DeviceResponse {
        boundRuleCodes = boundRuleCodes == null ? List.of() : List.copyOf(boundRuleCodes);
    }
}

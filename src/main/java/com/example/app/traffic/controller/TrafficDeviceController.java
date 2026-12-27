package com.example.app.traffic.controller;

import com.example.app.security.constant.RoleType;
import com.example.app.traffic.model.request.DeviceRequest;
import com.example.app.traffic.model.request.DeviceRuleBindRequest;
import com.example.app.traffic.model.response.DeviceResponse;
import com.example.app.traffic.model.response.PagedResponse;
import com.example.app.traffic.security.TenantAccessGuard;
import com.example.app.traffic.service.TrafficDeviceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Multi-tenant roadside traffic device registration and M:N rule-binding endpoints. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/traffic/devices")
public class TrafficDeviceController {

    private final TenantAccessGuard tenantAccessGuard;
    private final TrafficDeviceService trafficDeviceService;

    @PostMapping
    public ResponseEntity<DeviceResponse> create(
            @RequestHeader(value = TenantAccessGuard.TENANT_HEADER, required = false) String rawTenantId,
            @Valid @RequestBody DeviceRequest request) {
        String tenantId = tenantAccessGuard.requireTenantAccess(rawTenantId, RoleType.APP_MANAGER);
        return ResponseEntity.ok(trafficDeviceService.createDevice(tenantId, request));
    }

    @PutMapping("/{deviceCode}")
    public ResponseEntity<DeviceResponse> update(
            @RequestHeader(value = TenantAccessGuard.TENANT_HEADER, required = false) String rawTenantId,
            @PathVariable String deviceCode,
            @Valid @RequestBody DeviceRequest request) {
        String tenantId = tenantAccessGuard.requireTenantAccess(rawTenantId, RoleType.APP_MANAGER);
        return ResponseEntity.ok(trafficDeviceService.updateDevice(tenantId, deviceCode, request));
    }

    @PutMapping("/{deviceCode}/rules")
    public ResponseEntity<DeviceResponse> bindRules(
            @RequestHeader(value = TenantAccessGuard.TENANT_HEADER, required = false) String rawTenantId,
            @PathVariable String deviceCode,
            @Valid @RequestBody DeviceRuleBindRequest request) {
        String tenantId = tenantAccessGuard.requireTenantAccess(rawTenantId, RoleType.APP_MANAGER);
        return ResponseEntity.ok(trafficDeviceService.bindRules(tenantId, deviceCode, request));
    }

    @GetMapping("/{deviceCode}")
    public ResponseEntity<DeviceResponse> get(
            @RequestHeader(value = TenantAccessGuard.TENANT_HEADER, required = false) String rawTenantId,
            @PathVariable String deviceCode) {
        String tenantId = tenantAccessGuard.requireTenantAccess(rawTenantId, RoleType.APP_USER);
        return ResponseEntity.ok(trafficDeviceService.getDevice(tenantId, deviceCode));
    }

    @GetMapping
    public ResponseEntity<PagedResponse<DeviceResponse>> list(
            @RequestHeader(value = TenantAccessGuard.TENANT_HEADER, required = false) String rawTenantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        String tenantId = tenantAccessGuard.requireTenantAccess(rawTenantId, RoleType.APP_USER);
        return ResponseEntity.ok(trafficDeviceService.listDevices(tenantId, page, size));
    }
}

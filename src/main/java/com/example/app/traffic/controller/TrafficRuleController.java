package com.example.app.traffic.controller;

import com.example.app.security.constant.RoleType;
import com.example.app.traffic.model.request.RuleRequest;
import com.example.app.traffic.model.response.PagedResponse;
import com.example.app.traffic.model.response.RuleResponse;
import com.example.app.traffic.security.TenantAccessGuard;
import com.example.app.traffic.service.TrafficRuleService;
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

/** Multi-tenant reusable traffic violation rule management endpoints. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/traffic/rules")
public class TrafficRuleController {

    private final TenantAccessGuard tenantAccessGuard;
    private final TrafficRuleService trafficRuleService;

    @PostMapping
    public ResponseEntity<RuleResponse> create(
            @RequestHeader(value = TenantAccessGuard.TENANT_HEADER, required = false) String rawTenantId,
            @Valid @RequestBody RuleRequest request) {
        String tenantId = tenantAccessGuard.requireTenantAccess(rawTenantId, RoleType.APP_MANAGER);
        return ResponseEntity.ok(trafficRuleService.createRule(tenantId, request));
    }

    @PutMapping("/{ruleCode}")
    public ResponseEntity<RuleResponse> update(
            @RequestHeader(value = TenantAccessGuard.TENANT_HEADER, required = false) String rawTenantId,
            @PathVariable String ruleCode,
            @Valid @RequestBody RuleRequest request) {
        String tenantId = tenantAccessGuard.requireTenantAccess(rawTenantId, RoleType.APP_MANAGER);
        return ResponseEntity.ok(trafficRuleService.updateRule(tenantId, ruleCode, request));
    }

    @GetMapping("/{ruleCode}")
    public ResponseEntity<RuleResponse> get(
            @RequestHeader(value = TenantAccessGuard.TENANT_HEADER, required = false) String rawTenantId,
            @PathVariable String ruleCode) {
        String tenantId = tenantAccessGuard.requireTenantAccess(rawTenantId, RoleType.APP_USER);
        return ResponseEntity.ok(trafficRuleService.getRule(tenantId, ruleCode));
    }

    @GetMapping
    public ResponseEntity<PagedResponse<RuleResponse>> list(
            @RequestHeader(value = TenantAccessGuard.TENANT_HEADER, required = false) String rawTenantId,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        String tenantId = tenantAccessGuard.requireTenantAccess(rawTenantId, RoleType.APP_USER);
        return ResponseEntity.ok(trafficRuleService.listRules(tenantId, active, page, size));
    }
}

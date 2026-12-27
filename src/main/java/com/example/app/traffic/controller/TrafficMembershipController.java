package com.example.app.traffic.controller;

import com.example.app.security.constant.RoleType;
import com.example.app.traffic.model.request.TenantMembershipRequest;
import com.example.app.traffic.model.response.PagedResponse;
import com.example.app.traffic.model.response.TenantMembershipResponse;
import com.example.app.traffic.security.TenantAccessGuard;
import com.example.app.traffic.service.TenantMembershipService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Multi-tenant membership bootstrap and administration endpoints. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/traffic/memberships")
public class TrafficMembershipController {

    private final TenantAccessGuard tenantAccessGuard;
    private final TenantMembershipService tenantMembershipService;

    @PostMapping
    public ResponseEntity<TenantMembershipResponse> create(
            @RequestHeader(value = TenantAccessGuard.TENANT_HEADER, required = false) String rawTenantId,
            @Valid @RequestBody TenantMembershipRequest request) {
        String tenantId = tenantAccessGuard.requireTenantAccess(rawTenantId, RoleType.APP_ADMIN);
        return ResponseEntity.ok(tenantMembershipService.createMembership(tenantId, request));
    }

    @GetMapping
    public ResponseEntity<PagedResponse<TenantMembershipResponse>> list(
            @RequestHeader(value = TenantAccessGuard.TENANT_HEADER, required = false) String rawTenantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        String tenantId = tenantAccessGuard.requireTenantAccess(rawTenantId, RoleType.APP_ADMIN);
        return ResponseEntity.ok(tenantMembershipService.listMemberships(tenantId, page, size));
    }

    @DeleteMapping("/{username}")
    public ResponseEntity<TenantMembershipResponse> deactivate(
            @RequestHeader(value = TenantAccessGuard.TENANT_HEADER, required = false) String rawTenantId,
            @PathVariable String username) {
        String tenantId = tenantAccessGuard.requireTenantAccess(rawTenantId, RoleType.APP_ADMIN);
        return ResponseEntity.ok(tenantMembershipService.deactivateMembership(tenantId, username));
    }
}

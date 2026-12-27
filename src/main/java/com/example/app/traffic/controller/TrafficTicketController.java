package com.example.app.traffic.controller;

import com.example.app.security.constant.RoleType;
import com.example.app.traffic.model.request.ViolationEventRequest;
import com.example.app.traffic.model.response.PagedResponse;
import com.example.app.traffic.model.response.TicketResponse;
import com.example.app.traffic.model.response.ViolationEvaluationResponse;
import com.example.app.traffic.security.TenantAccessGuard;
import com.example.app.traffic.service.TicketService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Multi-tenant violation telemetry ingestion and issued-ticket query endpoints. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/traffic")
public class TrafficTicketController {

    private final TenantAccessGuard tenantAccessGuard;
    private final TicketService ticketService;

    @PostMapping("/violations")
    public ResponseEntity<ViolationEvaluationResponse> ingestViolation(
            @RequestHeader(value = TenantAccessGuard.TENANT_HEADER, required = false) String rawTenantId,
            @Valid @RequestBody ViolationEventRequest request) {
        String tenantId = tenantAccessGuard.requireTenantAccess(rawTenantId, RoleType.APP_USER);
        return ResponseEntity.ok(ticketService.evaluateViolation(tenantId, request));
    }

    @GetMapping("/tickets/{ticketId}")
    public ResponseEntity<TicketResponse> getTicket(
            @RequestHeader(value = TenantAccessGuard.TENANT_HEADER, required = false) String rawTenantId,
            @PathVariable String ticketId) {
        String tenantId = tenantAccessGuard.requireTenantAccess(rawTenantId, RoleType.APP_USER);
        return ResponseEntity.ok(ticketService.getTicket(tenantId, ticketId));
    }

    @GetMapping("/tickets")
    public ResponseEntity<PagedResponse<TicketResponse>> listTickets(
            @RequestHeader(value = TenantAccessGuard.TENANT_HEADER, required = false) String rawTenantId,
            @RequestParam(required = false) String deviceCode,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        String tenantId = tenantAccessGuard.requireTenantAccess(rawTenantId, RoleType.APP_USER);
        return ResponseEntity.ok(ticketService.listTickets(tenantId, deviceCode, page, size));
    }
}

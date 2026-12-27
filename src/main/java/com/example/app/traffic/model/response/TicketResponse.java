package com.example.app.traffic.model.response;

import com.example.app.traffic.model.entity.TriggeredRuleViolation;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Immutable representation of an issued traffic violation ticket. */
public record TicketResponse(
        String ticketId,
        String tenantId,
        String deviceCode,
        String eventId,
        String licensePlate,
        Instant occurredAt,
        BigDecimal totalFineAmount,
        String currency,
        List<TriggeredRuleViolation> violations,
        Instant issuedAt) {

    public TicketResponse {
        violations = violations == null ? List.of() : List.copyOf(violations);
    }
}

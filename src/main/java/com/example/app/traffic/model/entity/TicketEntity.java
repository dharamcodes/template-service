package com.example.app.traffic.model.entity;

import com.example.app.common.model.entity.BaseEntity;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/** Immutable-intent traffic violation ticket persisted in {@code traffic_tickets}. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@Document(collection = "traffic_tickets")
public class TicketEntity extends BaseEntity {

    @Id private String id;

    private String tenantId;

    private String deviceCode;

    private String eventId;

    private String licensePlate;

    private Instant occurredAt;

    private BigDecimal totalFineAmount;

    private String currency;

    private List<TriggeredRuleViolation> violations;

    private Instant issuedAt;
}

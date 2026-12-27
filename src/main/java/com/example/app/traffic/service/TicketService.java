package com.example.app.traffic.service;

import com.example.app.exception.AppException;
import com.example.app.exception.constant.ErrorType;
import com.example.app.traffic.constant.DeviceStatus;
import com.example.app.traffic.constant.RuleType;
import com.example.app.traffic.model.cache.DeviceRuleSnapshot;
import com.example.app.traffic.model.cache.RuleSnapshot;
import com.example.app.traffic.model.entity.TicketEntity;
import com.example.app.traffic.model.entity.TriggeredRuleViolation;
import com.example.app.traffic.model.request.ViolationEventRequest;
import com.example.app.traffic.model.response.PagedResponse;
import com.example.app.traffic.model.response.TicketResponse;
import com.example.app.traffic.model.response.ViolationEvaluationResponse;
import com.example.app.traffic.notification.NotificationService;
import com.example.app.traffic.repository.TrafficTicketRepository;
import com.example.app.traffic.rule.ViolationRuleEvaluator;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

/** Lock-free rule orchestrator issuing idempotent tickets before triggering {@link NotificationService}. */
@Service
public class TicketService {

    private static final int MIN_PAGE_SIZE = 1;
    private static final int MAX_PAGE_SIZE = 100;

    private final DeviceRuleCacheService deviceRuleCacheService;
    private final TrafficTicketRepository trafficTicketRepository;
    private final NotificationService notificationService;
    private final Map<RuleType, ViolationRuleEvaluator> evaluators;

    public TicketService(
            DeviceRuleCacheService deviceRuleCacheService,
            TrafficTicketRepository trafficTicketRepository,
            NotificationService notificationService,
            List<ViolationRuleEvaluator> ruleEvaluators) {
        this.deviceRuleCacheService = deviceRuleCacheService;
        this.trafficTicketRepository = trafficTicketRepository;
        this.notificationService = notificationService;
        EnumMap<RuleType, ViolationRuleEvaluator> registry = new EnumMap<>(RuleType.class);
        for (ViolationRuleEvaluator evaluator : ruleEvaluators) {
            registry.put(evaluator.supportedRuleType(), evaluator);
        }
        this.evaluators = Map.copyOf(registry);
    }

    /** Evaluates cached active device rules, atomically inserts ticket on violation, then notifies once. */
    public ViolationEvaluationResponse evaluateViolation(String tenantId, ViolationEventRequest request) {
        String eventId = normalizeRequiredToken(request.eventId());
        String deviceCode = DeviceRuleCacheService.normalizeCode(request.deviceCode());
        String licensePlate = normalizeRequiredToken(request.licensePlate()).toUpperCase(Locale.ROOT);
        DeviceRuleSnapshot snapshot = deviceRuleCacheService.getSnapshot(tenantId, deviceCode);
        if (snapshot.status() != DeviceStatus.ACTIVE) {
            throw new AppException(ErrorType.OPERATION_NOT_ALLOWED);
        }
        List<TriggeredRuleViolation> violations = evaluateActiveRules(snapshot.activeRules(), request);
        if (violations.isEmpty()) {
            return new ViolationEvaluationResponse(false, null);
        }
        TicketEntity persisted =
                trafficTicketRepository.insert(
                        buildTicketEntity(tenantId, deviceCode, eventId, licensePlate, request, snapshot, violations));
        TicketResponse ticketResponse = toResponse(persisted);
        notificationService.notifyTicketIssued(ticketResponse);
        return new ViolationEvaluationResponse(true, ticketResponse);
    }

    /** Fetches a single ticket scoped to {@code tenantId} or fails closed with {@code 404 E0004}. */
    public TicketResponse getTicket(String tenantId, String rawTicketId) {
        String ticketId = normalizeRequiredToken(rawTicketId);
        TicketEntity entity =
                trafficTicketRepository
                        .findByTenantIdAndId(tenantId, ticketId)
                        .orElseThrow(() -> new AppException(ErrorType.DATA_NOT_FOUND));
        return toResponse(entity);
    }

    /** Lists tickets in {@code tenantId} ordered by {@code occurredAt DESC} with optional {@code deviceCode} filter. */
    public PagedResponse<TicketResponse> listTickets(String tenantId, String rawDeviceCode, int page, int size) {
        Pageable pageable =
                PageRequest.of(
                        Math.max(0, page),
                        Math.clamp(size, MIN_PAGE_SIZE, MAX_PAGE_SIZE),
                        Sort.by(Sort.Direction.DESC, "occurredAt"));
        Page<TicketEntity> tickets =
                (rawDeviceCode == null || rawDeviceCode.isBlank())
                        ? trafficTicketRepository.findAllByTenantId(tenantId, pageable)
                        : trafficTicketRepository.findAllByTenantIdAndDeviceCode(
                                tenantId, DeviceRuleCacheService.normalizeCode(rawDeviceCode), pageable);
        return PagedResponse.from(tickets.map(TicketService::toResponse));
    }

    private List<TriggeredRuleViolation> evaluateActiveRules(
            List<RuleSnapshot> activeRules, ViolationEventRequest request) {
        List<TriggeredRuleViolation> triggered = new ArrayList<>();
        for (RuleSnapshot rule : activeRules) {
            ViolationRuleEvaluator evaluator = evaluators.get(rule.ruleType());
            if (evaluator != null) {
                evaluator.evaluate(rule, request).ifPresent(triggered::add);
            }
        }
        return List.copyOf(triggered);
    }

    private static TicketEntity buildTicketEntity(
            String tenantId,
            String deviceCode,
            String eventId,
            String licensePlate,
            ViolationEventRequest request,
            DeviceRuleSnapshot snapshot,
            List<TriggeredRuleViolation> violations) {
        BigDecimal totalFine =
                violations.stream().map(TriggeredRuleViolation::fineAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        Instant now = Instant.now();
        TicketEntity entity =
                TicketEntity.builder()
                        .id(UUID.randomUUID().toString())
                        .tenantId(tenantId)
                        .deviceCode(deviceCode)
                        .eventId(eventId)
                        .licensePlate(licensePlate)
                        .occurredAt(request.occurredAt())
                        .totalFineAmount(totalFine)
                        .currency(snapshot.activeRules().getFirst().currency())
                        .violations(violations)
                        .issuedAt(now)
                        .build();
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        return entity;
    }

    private static String normalizeRequiredToken(String rawValue) {
        if (rawValue == null || rawValue.isBlank()) {
            throw new AppException(ErrorType.INVALID_PARAMETER);
        }
        return rawValue.trim();
    }

    private static TicketResponse toResponse(TicketEntity entity) {
        return new TicketResponse(
                entity.getId(),
                entity.getTenantId(),
                entity.getDeviceCode(),
                entity.getEventId(),
                entity.getLicensePlate(),
                entity.getOccurredAt(),
                entity.getTotalFineAmount(),
                entity.getCurrency(),
                entity.getViolations(),
                entity.getIssuedAt());
    }
}

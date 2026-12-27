package com.example.app.traffic.service;

import com.example.app.exception.AppException;
import com.example.app.exception.constant.ErrorType;
import com.example.app.security.helper.IdentityContextUtils;
import com.example.app.traffic.constant.RuleType;
import com.example.app.traffic.model.entity.DeviceEntity;
import com.example.app.traffic.model.entity.RuleEntity;
import com.example.app.traffic.model.request.RuleRequest;
import com.example.app.traffic.model.response.PagedResponse;
import com.example.app.traffic.model.response.RuleResponse;
import com.example.app.traffic.repository.TrafficDeviceRepository;
import com.example.app.traffic.repository.TrafficRuleRepository;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

/** Manages reusable tenant-scoped violation rules and triggers bound-device cache eviction on updates. */
@Slf4j
@Service
@RequiredArgsConstructor
public class TrafficRuleService {

    private static final int MIN_PAGE_SIZE = 1;
    private static final int MAX_PAGE_SIZE = 100;

    private final TrafficRuleRepository trafficRuleRepository;
    private final TrafficDeviceRepository trafficDeviceRepository;
    private final DeviceRuleCacheService deviceRuleCacheService;

    /** Persists a new reusable rule within {@code tenantId} (unique conflict maps to {@code 409 E0006}). */
    public RuleResponse createRule(String tenantId, RuleRequest request) {
        String ruleCode = DeviceRuleCacheService.normalizeCode(request.ruleCode());
        String name = normalizeName(request.name());
        validateRuleThresholds(request);
        Instant now = Instant.now();
        RuleEntity entity =
                RuleEntity.builder()
                        .tenantId(tenantId)
                        .ruleCode(ruleCode)
                        .name(name)
                        .ruleType(request.ruleType())
                        .maxSpeedKmh(request.maxSpeedKmh())
                        .graceKmh(resolveGraceKmh(request))
                        .minRedDurationMillis(request.minRedDurationMillis())
                        .fineAmount(request.fineAmount())
                        .currency(normalizeCurrency(request.currency()))
                        .active(request.active() == null || request.active())
                        .build();
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        RuleEntity saved = trafficRuleRepository.insert(entity);
        log.info(
                "Created traffic rule tenantId='{}' ruleCode='{}' type={}",
                IdentityContextUtils.sanitizeForLog(tenantId),
                IdentityContextUtils.sanitizeForLog(ruleCode),
                saved.getRuleType());
        return toResponse(saved);
    }

    /** Updates an existing rule and invalidates every bound device snapshot in {@code tenantId}. */
    public RuleResponse updateRule(String tenantId, String pathRuleCode, RuleRequest request) {
        String ruleCode = DeviceRuleCacheService.normalizeCode(pathRuleCode);
        if (!ruleCode.equals(DeviceRuleCacheService.normalizeCode(request.ruleCode()))) {
            throw new AppException(ErrorType.INVALID_PARAMETER);
        }
        String name = normalizeName(request.name());
        validateRuleThresholds(request);
        RuleEntity existing =
                trafficRuleRepository
                        .findByTenantIdAndRuleCode(tenantId, ruleCode)
                        .orElseThrow(() -> new AppException(ErrorType.DATA_NOT_FOUND));
        String currency = normalizeCurrency(request.currency());
        verifyBoundDeviceCurrencyCohesion(tenantId, existing, currency);
        applyUpdates(existing, request, name, currency);
        RuleEntity saved = trafficRuleRepository.save(existing);
        deviceRuleCacheService.evictDevicesForRule(tenantId, saved.getId());
        log.info(
                "Updated traffic rule tenantId='{}' ruleCode='{}' active={}",
                IdentityContextUtils.sanitizeForLog(tenantId),
                IdentityContextUtils.sanitizeForLog(ruleCode),
                saved.isActive());
        return toResponse(saved);
    }

    /** Fetches a single reusable rule by {@code (tenantId, ruleCode)} or fails with {@code 404 E0004}. */
    public RuleResponse getRule(String tenantId, String rawRuleCode) {
        String ruleCode = DeviceRuleCacheService.normalizeCode(rawRuleCode);
        RuleEntity entity =
                trafficRuleRepository
                        .findByTenantIdAndRuleCode(tenantId, ruleCode)
                        .orElseThrow(() -> new AppException(ErrorType.DATA_NOT_FOUND));
        return toResponse(entity);
    }

    /** Lists rules in {@code tenantId} with optional {@code active} filter and clamped pagination. */
    public PagedResponse<RuleResponse> listRules(String tenantId, Boolean active, int page, int size) {
        Pageable pageable =
                PageRequest.of(
                        Math.max(0, page),
                        Math.clamp(size, MIN_PAGE_SIZE, MAX_PAGE_SIZE),
                        Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<RuleEntity> entities =
                active == null
                        ? trafficRuleRepository.findAllByTenantId(tenantId, pageable)
                        : trafficRuleRepository.findAllByTenantIdAndActive(tenantId, active, pageable);
        return PagedResponse.from(entities.map(TrafficRuleService::toResponse));
    }

    private void verifyBoundDeviceCurrencyCohesion(String tenantId, RuleEntity existing, String newCurrency) {
        if (existing.getCurrency().equals(newCurrency)) {
            return;
        }
        List<DeviceEntity> boundDevices =
                trafficDeviceRepository.findAllByTenantIdAndBoundRuleIdsContaining(tenantId, existing.getId());
        Set<String> siblingRuleIds =
                boundDevices.stream()
                        .filter(d -> d.getBoundRuleIds() != null)
                        .flatMap(d -> d.getBoundRuleIds().stream())
                        .filter(id -> !id.equals(existing.getId()))
                        .collect(Collectors.toSet());
        if (!siblingRuleIds.isEmpty()) {
            boolean mismatch =
                    trafficRuleRepository.findAllByTenantIdAndIdIn(tenantId, siblingRuleIds).stream()
                            .anyMatch(sibling -> !newCurrency.equals(sibling.getCurrency()));
            if (mismatch) {
                throw new AppException(ErrorType.INVALID_PARAMETER);
            }
        }
    }

    private static void applyUpdates(RuleEntity existing, RuleRequest request, String name, String currency) {
        existing.setName(name);
        existing.setRuleType(request.ruleType());
        existing.setMaxSpeedKmh(request.maxSpeedKmh());
        existing.setGraceKmh(resolveGraceKmh(request));
        existing.setMinRedDurationMillis(request.minRedDurationMillis());
        existing.setFineAmount(request.fineAmount());
        existing.setCurrency(currency);
        if (request.active() != null) {
            existing.setActive(request.active());
        }
        existing.setUpdatedAt(Instant.now());
    }

    private static void validateRuleThresholds(RuleRequest request) {
        switch (request.ruleType()) {
            case SPEED_LIMIT -> {
                if (request.maxSpeedKmh() == null) {
                    throw new AppException(ErrorType.INVALID_PARAMETER);
                }
            }
            case RED_LIGHT -> {
                if (request.minRedDurationMillis() == null) {
                    throw new AppException(ErrorType.INVALID_PARAMETER);
                }
            }
        }
    }

    private static Integer resolveGraceKmh(RuleRequest request) {
        if (request.ruleType() == RuleType.SPEED_LIMIT && request.graceKmh() == null) {
            return 0;
        }
        return request.graceKmh();
    }

    private static String normalizeName(String rawName) {
        String trimmed = rawName == null ? "" : rawName.trim();
        if (trimmed.isEmpty()) {
            throw new AppException(ErrorType.INVALID_PARAMETER);
        }
        return trimmed;
    }

    private static String normalizeCurrency(String rawCurrency) {
        return rawCurrency.trim().toUpperCase(Locale.ROOT);
    }

    private static RuleResponse toResponse(RuleEntity entity) {
        return new RuleResponse(
                entity.getTenantId(),
                entity.getRuleCode(),
                entity.getName(),
                entity.getRuleType(),
                entity.getMaxSpeedKmh(),
                entity.getGraceKmh(),
                entity.getMinRedDurationMillis(),
                entity.getFineAmount(),
                entity.getCurrency(),
                entity.isActive(),
                entity.getUpdatedAt());
    }
}

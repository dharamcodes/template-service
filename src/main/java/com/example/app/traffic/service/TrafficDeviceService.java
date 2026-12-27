package com.example.app.traffic.service;

import com.example.app.exception.AppException;
import com.example.app.exception.constant.ErrorType;
import com.example.app.security.helper.IdentityContextUtils;
import com.example.app.traffic.constant.DeviceStatus;
import com.example.app.traffic.model.entity.DeviceEntity;
import com.example.app.traffic.model.entity.RuleEntity;
import com.example.app.traffic.model.request.DeviceRequest;
import com.example.app.traffic.model.request.DeviceRuleBindRequest;
import com.example.app.traffic.model.response.DeviceResponse;
import com.example.app.traffic.model.response.PagedResponse;
import com.example.app.traffic.repository.TrafficDeviceRepository;
import com.example.app.traffic.repository.TrafficRuleRepository;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

/** Manages tenant-scoped enforcement devices, M:N rule bindings, and device cache invalidation. */
@Slf4j
@Service
@RequiredArgsConstructor
public class TrafficDeviceService {

    private static final int MAX_BOUND_RULES = 32;
    private static final int MIN_PAGE_SIZE = 1;
    private static final int MAX_PAGE_SIZE = 100;

    private final TrafficDeviceRepository trafficDeviceRepository;
    private final TrafficRuleRepository trafficRuleRepository;
    private final DeviceRuleCacheService deviceRuleCacheService;

    private record ResolvedRules(List<String> ruleIds, List<String> ruleCodes) {}

    /** Registers a new device within {@code tenantId} with optional initial rule bindings. */
    public DeviceResponse createDevice(String tenantId, DeviceRequest request) {
        String deviceCode = DeviceRuleCacheService.normalizeCode(request.deviceCode());
        String location = normalizeLocation(request.location());
        ResolvedRules bound = resolveAndValidateRules(tenantId, request.boundRuleCodes());
        Instant now = Instant.now();
        DeviceEntity entity =
                DeviceEntity.builder()
                        .tenantId(tenantId)
                        .deviceCode(deviceCode)
                        .deviceType(request.deviceType())
                        .location(location)
                        .status(request.status() == null ? DeviceStatus.ACTIVE : request.status())
                        .boundRuleIds(bound.ruleIds())
                        .build();
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        DeviceEntity saved = trafficDeviceRepository.insert(entity);
        deviceRuleCacheService.evictDevice(tenantId, deviceCode);
        log.info(
                "Registered traffic device tenantId='{}' deviceCode='{}' boundRules={}",
                IdentityContextUtils.sanitizeForLog(tenantId),
                IdentityContextUtils.sanitizeForLog(deviceCode),
                bound.ruleCodes().size());
        return toResponse(saved, bound.ruleCodes());
    }

    /** Updates device metadata/status (and rule bindings if supplied) and evicts device cache. */
    public DeviceResponse updateDevice(String tenantId, String pathDeviceCode, DeviceRequest request) {
        String deviceCode = DeviceRuleCacheService.normalizeCode(pathDeviceCode);
        if (!deviceCode.equals(DeviceRuleCacheService.normalizeCode(request.deviceCode()))) {
            throw new AppException(ErrorType.INVALID_PARAMETER);
        }
        String location = normalizeLocation(request.location());
        DeviceEntity existing = loadExistingDevice(tenantId, deviceCode);
        List<String> ruleCodes;
        if (request.boundRuleCodes() != null) {
            ResolvedRules bound = resolveAndValidateRules(tenantId, request.boundRuleCodes());
            existing.setBoundRuleIds(bound.ruleIds());
            ruleCodes = bound.ruleCodes();
        } else {
            ruleCodes = loadRuleCodesForIds(tenantId, existing.getBoundRuleIds());
        }
        existing.setDeviceType(request.deviceType());
        existing.setLocation(location);
        if (request.status() != null) {
            existing.setStatus(request.status());
        }
        existing.setUpdatedAt(Instant.now());
        DeviceEntity saved = trafficDeviceRepository.save(existing);
        deviceRuleCacheService.evictDevice(tenantId, deviceCode);
        return toResponse(saved, ruleCodes);
    }

    /** Atomically replaces M:N reusable rule bindings on {@code deviceCode} within {@code tenantId}. */
    public DeviceResponse bindRules(String tenantId, String pathDeviceCode, DeviceRuleBindRequest request) {
        String deviceCode = DeviceRuleCacheService.normalizeCode(pathDeviceCode);
        DeviceEntity existing = loadExistingDevice(tenantId, deviceCode);
        ResolvedRules bound = resolveAndValidateRules(tenantId, request.ruleCodes());
        existing.setBoundRuleIds(bound.ruleIds());
        existing.setUpdatedAt(Instant.now());
        DeviceEntity saved = trafficDeviceRepository.save(existing);
        deviceRuleCacheService.evictDevice(tenantId, deviceCode);
        log.info(
                "Updated rule bindings tenantId='{}' deviceCode='{}' count={}",
                IdentityContextUtils.sanitizeForLog(tenantId),
                IdentityContextUtils.sanitizeForLog(deviceCode),
                bound.ruleCodes().size());
        return toResponse(saved, bound.ruleCodes());
    }

    /** Fetches a single device and its bound rule codes by {@code (tenantId, deviceCode)}. */
    public DeviceResponse getDevice(String tenantId, String rawDeviceCode) {
        String deviceCode = DeviceRuleCacheService.normalizeCode(rawDeviceCode);
        DeviceEntity entity = loadExistingDevice(tenantId, deviceCode);
        return toResponse(entity, loadRuleCodesForIds(tenantId, entity.getBoundRuleIds()));
    }

    /** Lists devices in {@code tenantId} with a single batch rule-code lookup (zero N+1 queries). */
    public PagedResponse<DeviceResponse> listDevices(String tenantId, int page, int size) {
        Page<DeviceEntity> devices =
                trafficDeviceRepository.findAllByTenantId(
                        tenantId,
                        PageRequest.of(
                                Math.max(0, page),
                                Math.clamp(size, MIN_PAGE_SIZE, MAX_PAGE_SIZE),
                                Sort.by(Sort.Direction.ASC, "deviceCode")));
        Map<String, String> ruleIdToCode = batchLoadRuleCodeMap(tenantId, devices.getContent());
        Page<DeviceResponse> mapped =
                devices.map(device -> {
                    List<String> codes =
                            device.getBoundRuleIds() == null
                                    ? List.of()
                                    : device.getBoundRuleIds().stream()
                                            .map(ruleIdToCode::get)
                                            .filter(Objects::nonNull)
                                            .sorted()
                                            .toList();
                    return toResponse(device, codes);
                });
        return PagedResponse.from(mapped);
    }

    private ResolvedRules resolveAndValidateRules(String tenantId, Set<String> rawRuleCodes) {
        if (rawRuleCodes == null || rawRuleCodes.isEmpty()) {
            return new ResolvedRules(List.of(), List.of());
        }
        List<String> normalizedCodes =
                rawRuleCodes.stream().map(DeviceRuleCacheService::normalizeCode).distinct().sorted().toList();
        if (normalizedCodes.size() > MAX_BOUND_RULES) {
            throw new AppException(ErrorType.INVALID_PARAMETER);
        }
        List<RuleEntity> found =
                trafficRuleRepository.findAllByTenantIdAndRuleCodeIn(tenantId, normalizedCodes).stream()
                        .sorted(Comparator.comparing(RuleEntity::getRuleCode))
                        .toList();
        if (found.size() != normalizedCodes.size()) {
            throw new AppException(ErrorType.DATA_NOT_FOUND);
        }
        long distinctCurrencies = found.stream().map(RuleEntity::getCurrency).distinct().count();
        if (distinctCurrencies > 1) {
            throw new AppException(ErrorType.INVALID_PARAMETER);
        }
        return new ResolvedRules(
                found.stream().map(RuleEntity::getId).toList(), found.stream().map(RuleEntity::getRuleCode).toList());
    }

    private DeviceEntity loadExistingDevice(String tenantId, String deviceCode) {
        return trafficDeviceRepository
                .findByTenantIdAndDeviceCode(tenantId, deviceCode)
                .orElseThrow(() -> new AppException(ErrorType.DATA_NOT_FOUND));
    }

    private List<String> loadRuleCodesForIds(String tenantId, List<String> ruleIds) {
        if (ruleIds == null || ruleIds.isEmpty()) {
            return List.of();
        }
        return trafficRuleRepository.findAllByTenantIdAndIdIn(tenantId, ruleIds).stream()
                .map(RuleEntity::getRuleCode)
                .sorted()
                .toList();
    }

    private Map<String, String> batchLoadRuleCodeMap(String tenantId, List<DeviceEntity> devices) {
        Set<String> allRuleIds =
                devices.stream()
                        .filter(d -> d.getBoundRuleIds() != null)
                        .flatMap(d -> d.getBoundRuleIds().stream())
                        .collect(Collectors.toSet());
        if (allRuleIds.isEmpty()) {
            return Map.of();
        }
        return trafficRuleRepository.findAllByTenantIdAndIdIn(tenantId, allRuleIds).stream()
                .collect(Collectors.toMap(RuleEntity::getId, RuleEntity::getRuleCode));
    }

    private static String normalizeLocation(String rawLocation) {
        String trimmed = rawLocation == null ? "" : rawLocation.trim();
        if (trimmed.isEmpty()) {
            throw new AppException(ErrorType.INVALID_PARAMETER);
        }
        return trimmed;
    }

    private static DeviceResponse toResponse(DeviceEntity entity, List<String> boundRuleCodes) {
        return new DeviceResponse(
                entity.getTenantId(),
                entity.getDeviceCode(),
                entity.getDeviceType(),
                entity.getLocation(),
                entity.getStatus(),
                boundRuleCodes,
                entity.getUpdatedAt());
    }
}

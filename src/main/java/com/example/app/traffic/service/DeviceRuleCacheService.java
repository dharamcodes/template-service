package com.example.app.traffic.service;

import com.example.app.common.cache.CacheSpec;
import com.example.app.exception.AppException;
import com.example.app.exception.constant.ErrorType;
import com.example.app.traffic.model.cache.DeviceRuleSnapshot;
import com.example.app.traffic.model.cache.RuleSnapshot;
import com.example.app.traffic.model.entity.DeviceEntity;
import com.example.app.traffic.model.entity.RuleEntity;
import com.example.app.traffic.repository.TrafficDeviceRepository;
import com.example.app.traffic.repository.TrafficRuleRepository;
import com.github.benmanes.caffeine.cache.Cache;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.stereotype.Service;

/** Stampede-safe Caffeine snapshot loader and M:N invalidator for device-to-rule bindings. */
@Service
@RequiredArgsConstructor
public class DeviceRuleCacheService {

    private static final Pattern CODE_PATTERN = Pattern.compile("^[A-Z0-9][A-Z0-9_-]{1,62}$");

    private final TrafficDeviceRepository trafficDeviceRepository;
    private final TrafficRuleRepository trafficRuleRepository;
    private final CacheManager cacheManager;

    /** Resolves an immutable {@link DeviceRuleSnapshot} atomically or fails with {@code 404 E0004}. */
    public DeviceRuleSnapshot getSnapshot(String tenantId, String rawDeviceCode) {
        String deviceCode = normalizeCode(rawDeviceCode);
        Object cached =
                nativeCache().get(cacheKey(tenantId, deviceCode), _ -> loadSnapshotOrNull(tenantId, deviceCode));
        if (cached == null) {
            throw new AppException(ErrorType.DATA_NOT_FOUND);
        }
        return (DeviceRuleSnapshot) cached;
    }

    /** Invalidates the cached snapshot for a single {@code (tenantId, deviceCode)} pair. */
    public void evictDevice(String tenantId, String rawDeviceCode) {
        String deviceCode = normalizeCode(rawDeviceCode);
        nativeCache().invalidate(cacheKey(tenantId, deviceCode));
    }

    /** Invalidates cached snapshots for every device in {@code tenantId} bound to {@code ruleId}. */
    public void evictDevicesForRule(String tenantId, String ruleId) {
        List<String> keys =
                trafficDeviceRepository.findAllByTenantIdAndBoundRuleIdsContaining(tenantId, ruleId).stream()
                        .map(device -> cacheKey(tenantId, device.getDeviceCode()))
                        .toList();
        if (!keys.isEmpty()) {
            nativeCache().invalidateAll(keys);
        }
    }

    /** Normalizes and validates a rule or device business code (`^[A-Z0-9][A-Z0-9_-]{1,62}$`). */
    public static String normalizeCode(String rawCode) {
        if (rawCode == null || rawCode.isBlank()) {
            throw new AppException(ErrorType.INVALID_PARAMETER);
        }
        String normalized = rawCode.trim().toUpperCase(Locale.ROOT);
        if (!CODE_PATTERN.matcher(normalized).matches()) {
            throw new AppException(ErrorType.INVALID_PARAMETER);
        }
        return normalized;
    }

    private DeviceRuleSnapshot loadSnapshotOrNull(String tenantId, String deviceCode) {
        DeviceEntity device = trafficDeviceRepository.findByTenantIdAndDeviceCode(tenantId, deviceCode).orElse(null);
        if (device == null) {
            return null;
        }
        List<String> ruleIds = device.getBoundRuleIds();
        List<RuleSnapshot> activeRules =
                (ruleIds == null || ruleIds.isEmpty())
                        ? List.of()
                        : trafficRuleRepository.findAllByTenantIdAndIdIn(tenantId, ruleIds).stream()
                                .filter(RuleEntity::isActive)
                                .map(DeviceRuleCacheService::toRuleSnapshot)
                                .sorted(Comparator.comparing(RuleSnapshot::ruleCode))
                                .toList();
        return new DeviceRuleSnapshot(
                device.getTenantId(),
                device.getId(),
                device.getDeviceCode(),
                device.getDeviceType(),
                device.getLocation(),
                device.getStatus(),
                activeRules);
    }

    private Cache<Object, Object> nativeCache() {
        org.springframework.cache.Cache springCache =
                Objects.requireNonNull(
                        cacheManager.getCache(CacheSpec.Names.TRAFFIC_DEVICE_RULES),
                        "trafficDeviceRules cache not configured");
        return ((CaffeineCache) springCache).getNativeCache();
    }

    private static String cacheKey(String tenantId, String deviceCode) {
        return tenantId + ":" + deviceCode;
    }

    private static RuleSnapshot toRuleSnapshot(RuleEntity entity) {
        return new RuleSnapshot(
                entity.getId(),
                entity.getRuleCode(),
                entity.getName(),
                entity.getRuleType(),
                entity.getMaxSpeedKmh(),
                entity.getGraceKmh(),
                entity.getMinRedDurationMillis(),
                entity.getFineAmount(),
                entity.getCurrency(),
                entity.isActive());
    }
}

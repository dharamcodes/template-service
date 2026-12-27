package com.example.app.traffic.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.app.common.config.CacheConfig;
import com.example.app.exception.AppException;
import com.example.app.exception.constant.ErrorType;
import com.example.app.traffic.constant.DeviceStatus;
import com.example.app.traffic.constant.DeviceType;
import com.example.app.traffic.constant.RuleType;
import com.example.app.traffic.model.cache.DeviceRuleSnapshot;
import com.example.app.traffic.model.cache.RuleSnapshot;
import com.example.app.traffic.model.entity.DeviceEntity;
import com.example.app.traffic.model.entity.RuleEntity;
import com.example.app.traffic.repository.TrafficDeviceRepository;
import com.example.app.traffic.repository.TrafficRuleRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cache.CacheManager;
import org.springframework.cache.support.SimpleCacheManager;

class DeviceRuleCacheServiceTest {

    private TrafficDeviceRepository trafficDeviceRepository;
    private TrafficRuleRepository trafficRuleRepository;
    private DeviceRuleCacheService deviceRuleCacheService;

    @BeforeEach
    void setUp() {
        trafficDeviceRepository = mock(TrafficDeviceRepository.class);
        trafficRuleRepository = mock(TrafficRuleRepository.class);
        CacheManager cacheManager = new CacheConfig().cacheManager();
        ((SimpleCacheManager) cacheManager).afterPropertiesSet();
        deviceRuleCacheService =
                new DeviceRuleCacheService(trafficDeviceRepository, trafficRuleRepository, cacheManager);
    }

    @Test
    void getSnapshot_FiltersInactiveRulesSortsByCodeAndCoalescesConcurrentMisses() throws Exception {
        DeviceEntity device =
                DeviceEntity.builder()
                        .id("dev-1")
                        .tenantId("metro-nyc")
                        .deviceCode("CAM-01")
                        .deviceType(DeviceType.MULTI_SENSOR)
                        .location("5th Ave")
                        .status(DeviceStatus.ACTIVE)
                        .boundRuleIds(List.of("r-2", "r-1", "r-3"))
                        .build();
        RuleEntity activeSpeed =
                RuleEntity.builder()
                        .id("r-2")
                        .tenantId("metro-nyc")
                        .ruleCode("SPEED-50")
                        .name("Zone 50")
                        .ruleType(RuleType.SPEED_LIMIT)
                        .maxSpeedKmh(50)
                        .graceKmh(5)
                        .fineAmount(new BigDecimal("120.00"))
                        .currency("USD")
                        .active(true)
                        .build();
        RuleEntity activeRed =
                RuleEntity.builder()
                        .id("r-1")
                        .tenantId("metro-nyc")
                        .ruleCode("RED-500")
                        .name("Red Light")
                        .ruleType(RuleType.RED_LIGHT)
                        .minRedDurationMillis(500)
                        .fineAmount(new BigDecimal("250.00"))
                        .currency("USD")
                        .active(true)
                        .build();
        RuleEntity inactiveRule =
                RuleEntity.builder()
                        .id("r-3")
                        .tenantId("metro-nyc")
                        .ruleCode("ARCHIVE-10")
                        .name("Archived")
                        .ruleType(RuleType.SPEED_LIMIT)
                        .maxSpeedKmh(30)
                        .graceKmh(0)
                        .fineAmount(new BigDecimal("90.00"))
                        .currency("USD")
                        .active(false)
                        .build();

        when(trafficDeviceRepository.findByTenantIdAndDeviceCode("metro-nyc", "CAM-01"))
                .thenReturn(Optional.of(device));
        when(trafficRuleRepository.findAllByTenantIdAndIdIn("metro-nyc", List.of("r-2", "r-1", "r-3")))
                .thenReturn(List.of(activeSpeed, activeRed, inactiveRule));

        int threads = 8;
        CyclicBarrier barrier = new CyclicBarrier(threads);
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            List<Callable<DeviceRuleSnapshot>> tasks =
                    java.util.stream.IntStream.range(0, threads)
                            .<Callable<DeviceRuleSnapshot>>mapToObj(_ ->
                                    () -> {
                                        barrier.await(5, TimeUnit.SECONDS);
                                        return deviceRuleCacheService.getSnapshot("metro-nyc", "  cam-01  ");
                                    })
                            .toList();
            for (Future<DeviceRuleSnapshot> future : pool.invokeAll(tasks)) {
                DeviceRuleSnapshot snapshot = future.get(5, TimeUnit.SECONDS);
                assertThat(snapshot.activeRules())
                        .extracting(RuleSnapshot::ruleCode)
                        .containsExactly("RED-500", "SPEED-50");
            }
        }

        // Atomic Caffeine Cache.get(key, loader) coalesced cold miss into exactly 1 DB load
        verify(trafficDeviceRepository, times(1)).findByTenantIdAndDeviceCode("metro-nyc", "CAM-01");
        verify(trafficRuleRepository, times(1)).findAllByTenantIdAndIdIn("metro-nyc", List.of("r-2", "r-1", "r-3"));
    }

    @Test
    void evictDevicesForRule_InvalidatesAllBoundDevicesAcrossMtoNTopology() {
        DeviceEntity cam1 =
                DeviceEntity.builder()
                        .id("d-1")
                        .tenantId("metro-nyc")
                        .deviceCode("CAM-01")
                        .deviceType(DeviceType.SPEED_CAMERA)
                        .location("Loc 1")
                        .status(DeviceStatus.ACTIVE)
                        .boundRuleIds(List.of("r-shared"))
                        .build();
        DeviceEntity cam2 =
                DeviceEntity.builder()
                        .id("d-2")
                        .tenantId("metro-nyc")
                        .deviceCode("CAM-02")
                        .deviceType(DeviceType.SPEED_CAMERA)
                        .location("Loc 2")
                        .status(DeviceStatus.ACTIVE)
                        .boundRuleIds(List.of("r-shared"))
                        .build();
        DeviceEntity unboundCam =
                DeviceEntity.builder()
                        .id("d-3")
                        .tenantId("metro-nyc")
                        .deviceCode("CAM-03")
                        .deviceType(DeviceType.RADAR_SENSOR)
                        .location("Loc 3")
                        .status(DeviceStatus.ACTIVE)
                        .boundRuleIds(List.of())
                        .build();
        RuleEntity sharedRuleV1 =
                RuleEntity.builder()
                        .id("r-shared")
                        .tenantId("metro-nyc")
                        .ruleCode("SPEED-60")
                        .name("Speed 60")
                        .ruleType(RuleType.SPEED_LIMIT)
                        .maxSpeedKmh(60)
                        .graceKmh(5)
                        .fineAmount(new BigDecimal("100.00"))
                        .currency("USD")
                        .active(true)
                        .build();

        when(trafficDeviceRepository.findByTenantIdAndDeviceCode("metro-nyc", "CAM-01")).thenReturn(Optional.of(cam1));
        when(trafficDeviceRepository.findByTenantIdAndDeviceCode("metro-nyc", "CAM-02")).thenReturn(Optional.of(cam2));
        when(trafficDeviceRepository.findByTenantIdAndDeviceCode("metro-nyc", "CAM-03"))
                .thenReturn(Optional.of(unboundCam));
        when(trafficRuleRepository.findAllByTenantIdAndIdIn("metro-nyc", List.of("r-shared")))
                .thenReturn(List.of(sharedRuleV1));

        assertThat(deviceRuleCacheService.getSnapshot("metro-nyc", "CAM-01").activeRules().getFirst().maxSpeedKmh())
                .isEqualTo(60);
        assertThat(deviceRuleCacheService.getSnapshot("metro-nyc", "CAM-02").activeRules().getFirst().maxSpeedKmh())
                .isEqualTo(60);
        assertThat(deviceRuleCacheService.getSnapshot("metro-nyc", "CAM-03").activeRules()).isEmpty();

        // Update shared rule to maxSpeedKmh=45 and evict all devices bound to r-shared
        RuleEntity sharedRuleV2 =
                RuleEntity.builder()
                        .id("r-shared")
                        .tenantId("metro-nyc")
                        .ruleCode("SPEED-60")
                        .name("Speed 45 School")
                        .ruleType(RuleType.SPEED_LIMIT)
                        .maxSpeedKmh(45)
                        .graceKmh(2)
                        .fineAmount(new BigDecimal("180.00"))
                        .currency("USD")
                        .active(true)
                        .build();
        when(trafficRuleRepository.findAllByTenantIdAndIdIn("metro-nyc", List.of("r-shared")))
                .thenReturn(List.of(sharedRuleV2));
        when(trafficDeviceRepository.findAllByTenantIdAndBoundRuleIdsContaining("metro-nyc", "r-shared"))
                .thenReturn(List.of(cam1, cam2));

        deviceRuleCacheService.evictDevicesForRule("metro-nyc", "r-shared");

        // CAM-01 and CAM-02 reload fresh v2 rule; CAM-03 remains cached (still 1 DB load)
        assertThat(deviceRuleCacheService.getSnapshot("metro-nyc", "CAM-01").activeRules().getFirst().maxSpeedKmh())
                .isEqualTo(45);
        assertThat(deviceRuleCacheService.getSnapshot("metro-nyc", "CAM-02").activeRules().getFirst().maxSpeedKmh())
                .isEqualTo(45);
        assertThat(deviceRuleCacheService.getSnapshot("metro-nyc", "CAM-03").activeRules()).isEmpty();

        verify(trafficDeviceRepository, times(2)).findByTenantIdAndDeviceCode("metro-nyc", "CAM-01");
        verify(trafficDeviceRepository, times(2)).findByTenantIdAndDeviceCode("metro-nyc", "CAM-02");
        verify(trafficDeviceRepository, times(1)).findByTenantIdAndDeviceCode("metro-nyc", "CAM-03");

        // Evicting a rule with 0 bound devices is a safe no-op
        when(trafficDeviceRepository.findAllByTenantIdAndBoundRuleIdsContaining("metro-nyc", "r-unused"))
                .thenReturn(List.of());
        deviceRuleCacheService.evictDevicesForRule("metro-nyc", "r-unused");
    }

    @Test
    void getSnapshotAndNormalizeCode_MissingDeviceAndInvalidCodes_FailClosed() {
        when(trafficDeviceRepository.findByTenantIdAndDeviceCode("metro-nyc", "MISSING-01"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> deviceRuleCacheService.getSnapshot("metro-nyc", "MISSING-01"))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.DATA_NOT_FOUND);

        assertThatThrownBy(() -> DeviceRuleCacheService.normalizeCode(null))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.INVALID_PARAMETER);

        assertThatThrownBy(() -> DeviceRuleCacheService.normalizeCode("x"))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.INVALID_PARAMETER);
    }
}

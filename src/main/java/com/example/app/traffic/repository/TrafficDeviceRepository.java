package com.example.app.traffic.repository;

import com.example.app.traffic.model.entity.DeviceEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

/** Tenant-prefixed persistence port for {@link DeviceEntity}. */
public interface TrafficDeviceRepository extends MongoRepository<DeviceEntity, String> {

    Optional<DeviceEntity> findByTenantIdAndDeviceCode(String tenantId, String deviceCode);

    List<DeviceEntity> findAllByTenantIdAndBoundRuleIdsContaining(String tenantId, String ruleId);

    Page<DeviceEntity> findAllByTenantId(String tenantId, Pageable pageable);
}

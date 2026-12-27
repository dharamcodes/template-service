package com.example.app.traffic.repository;

import com.example.app.traffic.model.entity.TicketEntity;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

/** Tenant-prefixed persistence port for {@link TicketEntity}. */
public interface TrafficTicketRepository extends MongoRepository<TicketEntity, String> {

    Optional<TicketEntity> findByTenantIdAndId(String tenantId, String id);

    Page<TicketEntity> findAllByTenantId(String tenantId, Pageable pageable);

    Page<TicketEntity> findAllByTenantIdAndDeviceCode(String tenantId, String deviceCode, Pageable pageable);

    long countByTenantIdAndDeviceCodeAndEventId(String tenantId, String deviceCode, String eventId);
}

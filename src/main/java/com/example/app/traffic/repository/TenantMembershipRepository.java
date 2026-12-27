package com.example.app.traffic.repository;

import com.example.app.traffic.model.entity.TenantMembershipEntity;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

/** Tenant-prefixed persistence port for {@link TenantMembershipEntity}. */
public interface TenantMembershipRepository extends MongoRepository<TenantMembershipEntity, String> {

    Optional<TenantMembershipEntity> findByTenantIdAndUsername(String tenantId, String username);

    Page<TenantMembershipEntity> findAllByTenantId(String tenantId, Pageable pageable);
}

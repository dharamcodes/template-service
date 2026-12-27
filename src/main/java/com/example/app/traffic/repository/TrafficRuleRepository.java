package com.example.app.traffic.repository;

import com.example.app.traffic.model.entity.RuleEntity;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

/** Tenant-prefixed persistence port for {@link RuleEntity}. */
public interface TrafficRuleRepository extends MongoRepository<RuleEntity, String> {

    Optional<RuleEntity> findByTenantIdAndRuleCode(String tenantId, String ruleCode);

    List<RuleEntity> findAllByTenantIdAndRuleCodeIn(String tenantId, Collection<String> ruleCodes);

    List<RuleEntity> findAllByTenantIdAndIdIn(String tenantId, Collection<String> ids);

    Page<RuleEntity> findAllByTenantId(String tenantId, Pageable pageable);

    Page<RuleEntity> findAllByTenantIdAndActive(String tenantId, boolean active, Pageable pageable);
}

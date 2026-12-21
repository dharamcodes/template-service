package com.example.app.workflow.service;

import com.example.app.common.cache.CacheSpec;
import com.example.app.workflow.domain.WorkflowSnapshot;
import com.example.app.workflow.mapper.WorkflowMapper;
import com.example.app.workflow.repository.WorkflowRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

/**
 * Spring-proxied Caffeine cache boundary for immutable {@link WorkflowSnapshot} projections, isolating caching from
 * service self-invocation and keeping derived state outside the cache.
 */
@Service
@RequiredArgsConstructor
public class WorkflowSnapshotStore {

    private final WorkflowRepository workflowRepository;
    private final WorkflowMapper workflowMapper;

    @Cacheable(
            cacheNames = CacheSpec.Names.WORKFLOW_BY_ID,
            key = "#identifier",
            condition = "#identifier != null",
            unless = "#result == null")
    public WorkflowSnapshot findActiveSnapshot(String identifier) {
        if (identifier == null || identifier.isBlank()) {
            return null;
        }
        return workflowRepository
                .findByIdentifierAndIsActiveTrue(identifier)
                .map(workflowMapper::toSnapshot)
                .orElse(null);
    }

    @CacheEvict(cacheNames = CacheSpec.Names.WORKFLOW_BY_ID, key = "#identifier", condition = "#identifier != null")
    public void evict(String identifier) {
        // Eviction handled declaratively by Spring Cache interceptor.
    }
}

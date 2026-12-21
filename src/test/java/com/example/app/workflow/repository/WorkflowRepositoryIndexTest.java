package com.example.app.workflow.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.app.common.BaseTestSetup;
import com.example.app.common.cache.CacheSpec;
import com.example.app.workflow.domain.WorkflowSnapshot;
import com.example.app.workflow.model.entity.WorkflowEntity;
import com.example.app.workflow.service.WorkflowSnapshotStore;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort.Direction;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.IndexField;
import org.springframework.data.mongodb.core.index.IndexInfo;

@SpringBootTest
@AutoConfigureMockMvc
class WorkflowRepositoryIndexTest extends BaseTestSetup {

    @Autowired private MongoTemplate mongoTemplate;
    @Autowired private WorkflowRepository workflowRepository;
    @Autowired private WorkflowSnapshotStore workflowSnapshotStore;
    @Autowired private CacheManager cacheManager;
    @Autowired private Clock clock;

    @Test
    @DisplayName(
            "Integration: TimeConfig exposes UTC Clock and MongoIndexInitializer creates all 4 workflow ESR indexes")
    void shouldExposeUtcClockAndCreateAllWorkflowEsrIndexes() {
        assertThat(clock.getZone()).isEqualTo(ZoneOffset.UTC);

        List<IndexInfo> indexes = mongoTemplate.indexOps("workflows").getIndexInfo();

        IndexInfo identifierIdx = findIndex(indexes, "uniq_workflow_identifier");
        assertThat(identifierIdx.isUnique()).isTrue();
        assertThat(identifierIdx.getIndexFields()).containsExactly(IndexField.create("identifier", Direction.ASC));

        IndexInfo activeNameIdx = findIndex(indexes, "uniq_workflow_owner_active_name");
        assertThat(activeNameIdx.isUnique()).isTrue();
        assertThat(activeNameIdx.getPartialFilterExpression()).contains("\"isActive\": true");
        assertThat(activeNameIdx.getIndexFields())
                .containsExactly(
                        IndexField.create("ownerUsername", Direction.ASC),
                        IndexField.create("normalizedName", Direction.ASC));

        IndexInfo createdEsrIdx = findIndex(indexes, "idx_workflow_owner_active_created_esr");
        assertThat(createdEsrIdx.isUnique()).isFalse();
        assertThat(createdEsrIdx.getIndexFields())
                .containsExactly(
                        IndexField.create("ownerUsername", Direction.ASC),
                        IndexField.create("isActive", Direction.ASC),
                        IndexField.create("createdAt", Direction.DESC));

        IndexInfo windowEsrIdx = findIndex(indexes, "idx_workflow_owner_active_window_esr");
        assertThat(windowEsrIdx.isUnique()).isFalse();
        assertThat(windowEsrIdx.getIndexFields())
                .containsExactly(
                        IndexField.create("ownerUsername", Direction.ASC),
                        IndexField.create("isActive", Direction.ASC),
                        IndexField.create("startTime", Direction.ASC),
                        IndexField.create("endTime", Direction.ASC));
    }

    @Test
    @DisplayName("Integration: Partial unique index rejects duplicate active owner name and allows reuse after delete")
    void shouldEnforceActiveOwnerNameUniquenessAndAllowReuseAfterSoftDelete() {
        Instant start = Instant.parse("2026-12-21T12:00:00Z");
        Instant end = Instant.parse("2026-12-21T13:00:00Z");

        WorkflowEntity first =
                workflowRepository.save(
                        WorkflowEntity.builder()
                                .ownerUsername(uuid)
                                .name("Deploy Pipeline")
                                .normalizedName("deploy pipeline")
                                .description("Primary")
                                .startTime(start)
                                .endTime(end)
                                .isActive(true)
                                .build());

        assertThat(first.getIdentifier()).isNotBlank();
        assertThat(first.getVersion()).isNotNull();

        WorkflowEntity duplicate =
                WorkflowEntity.builder()
                        .ownerUsername(uuid)
                        .name("DEPLOY PIPELINE")
                        .normalizedName("deploy pipeline")
                        .startTime(start)
                        .endTime(end)
                        .isActive(true)
                        .build();

        assertThatThrownBy(() -> workflowRepository.save(duplicate)).isInstanceOf(DuplicateKeyException.class);

        WorkflowEntity differentOwner =
                workflowRepository.save(
                        WorkflowEntity.builder()
                                .ownerUsername(adminUserName)
                                .name("Deploy Pipeline")
                                .normalizedName("deploy pipeline")
                                .startTime(start)
                                .endTime(end)
                                .isActive(true)
                                .build());
        assertThat(differentOwner.getIdentifier()).isNotBlank();

        first.setIsActive(false);
        workflowRepository.save(first);

        WorkflowEntity reused =
                workflowRepository.save(
                        WorkflowEntity.builder()
                                .ownerUsername(uuid)
                                .name("Deploy Pipeline")
                                .normalizedName("deploy pipeline")
                                .description("Recreated")
                                .startTime(start)
                                .endTime(end)
                                .isActive(true)
                                .build());
        assertThat(reused.getIdentifier()).isNotBlank().isNotEqualTo(first.getIdentifier());
    }

    @Test
    @DisplayName("Integration: WorkflowSnapshotStore caches active snapshots, skips nulls, and evicts on demand")
    void shouldCacheAndEvictWorkflowSnapshots() {
        Instant start = Instant.parse("2026-12-21T14:00:00Z");
        Instant end = Instant.parse("2026-12-21T15:00:00Z");

        WorkflowEntity saved =
                workflowRepository.save(
                        WorkflowEntity.builder()
                                .ownerUsername(uuid)
                                .name("Cacheable Flow")
                                .normalizedName("cacheable flow")
                                .description("v1")
                                .startTime(start)
                                .endTime(end)
                                .isActive(true)
                                .build());

        assertThat(workflowSnapshotStore.findActiveSnapshot(null)).isNull();
        assertThat(workflowSnapshotStore.findActiveSnapshot("   ")).isNull();
        assertThat(workflowSnapshotStore.findActiveSnapshot("nonexistent-id")).isNull();

        Cache cache = cacheManager.getCache(CacheSpec.Names.WORKFLOW_BY_ID);
        assertThat(cache).isNotNull();
        assertThat(cache.get("nonexistent-id")).isNull();

        WorkflowSnapshot firstRead = workflowSnapshotStore.findActiveSnapshot(saved.getIdentifier());
        assertThat(firstRead).isNotNull();
        assertThat(firstRead.description()).isEqualTo("v1");
        assertThat(firstRead.active()).isTrue();
        assertThat(cache.get(saved.getIdentifier())).isNotNull();

        saved.setDescription("v2");
        workflowRepository.save(saved);

        WorkflowSnapshot cachedRead = workflowSnapshotStore.findActiveSnapshot(saved.getIdentifier());
        assertThat(cachedRead).isNotNull();
        assertThat(cachedRead.description()).isEqualTo("v1");

        workflowSnapshotStore.evict(saved.getIdentifier());
        workflowSnapshotStore.evict(null);
        assertThat(cache.get(saved.getIdentifier())).isNull();

        WorkflowSnapshot freshRead = workflowSnapshotStore.findActiveSnapshot(saved.getIdentifier());
        assertThat(freshRead).isNotNull();
        assertThat(freshRead.description()).isEqualTo("v2");
    }

    private static IndexInfo findIndex(List<IndexInfo> indexes, String name) {
        return indexes.stream()
                .filter(idx -> name.equals(idx.getName()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Expected index '" + name + "' missing on 'workflows'"));
    }
}

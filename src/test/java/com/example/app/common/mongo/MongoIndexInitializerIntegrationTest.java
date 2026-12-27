package com.example.app.common.mongo;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.app.common.BaseTestSetup;
import com.example.app.common.props.MongoIndexProps;
import com.example.app.common.props.mongo.MongoIndexDefinition;
import com.example.app.common.props.mongo.MongoIndexKey;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.IndexInfo;

@SpringBootTest
@AutoConfigureMockMvc
class MongoIndexInitializerIntegrationTest extends BaseTestSetup {

    @Autowired private MongoTemplate mongoTemplate;

    @Autowired private MongoIndexProps mongoIndexProps;

    @Autowired private MongoIndexInitializer mongoIndexInitializer;

    @Test
    @DisplayName("Integration: Loads all YAML index definitions and creates them across MongoDB collections")
    void shouldLoadYamlDefinitionsAndCreateIndexesOnStartup() {
        assertThat(mongoIndexProps.isEnabled()).isTrue();
        assertThat(mongoIndexProps.getDefinitions()).hasSize(13);

        assertIndexExists("accounts", "uniq_account_identifier", true);
        assertIndexExists("accounts", "uniq_account_active_email", true);
        assertIndexExists("identities", "uniq_auth_username", true);
        assertIndexExists("password_reset_tokens", "uniq_reset_token_hash", true);
        assertIndexExists("password_reset_tokens", "ttl_reset_token_expires_at", false);
        assertIndexExists("tenant_memberships", "uniq_tenant_membership_user", true);
        assertIndexExists("traffic_rules", "uniq_traffic_rule_tenant_code", true);
        assertIndexExists("traffic_rules", "idx_traffic_rule_tenant_active_created", false);
        assertIndexExists("traffic_devices", "uniq_traffic_device_tenant_code", true);
        assertIndexExists("traffic_devices", "idx_traffic_device_tenant_bound_rules", false);
        assertIndexExists("traffic_tickets", "uniq_ticket_tenant_device_event", true);
        assertIndexExists("traffic_tickets", "idx_ticket_tenant_occurred", false);
        assertIndexExists("traffic_tickets", "idx_ticket_tenant_device_occurred", false);
    }

    @Test
    @DisplayName("Integration: Recreates missing index when dropped and re-initialized on restart/reload")
    void shouldRecreateMissingIndexOnReload() {
        mongoTemplate.indexOps("accounts").dropIndex("uniq_account_active_email");

        List<String> namesAfterDrop =
                mongoTemplate.indexOps("accounts").getIndexInfo().stream().map(IndexInfo::getName).toList();
        assertThat(namesAfterDrop).doesNotContain("uniq_account_active_email");
        assertThat(namesAfterDrop).contains("uniq_account_identifier");

        mongoIndexInitializer.initializeMissingIndexes();

        assertIndexExists("accounts", "uniq_account_active_email", true);
        assertIndexExists("accounts", "uniq_account_identifier", true);
    }

    @Test
    @DisplayName("Integration: Creates custom index with TTL, sparse, hidden on a new collection")
    void shouldCreateCustomOptionsOnNewCollection() {
        String customCollection = "temp_index_test_" + uuid.substring(0, 8);

        MongoIndexKey key = new MongoIndexKey();
        key.setField("expiresAt");
        key.setDirection("-1");

        MongoIndexDefinition customDef = new MongoIndexDefinition();
        customDef.setCollection(customCollection);
        customDef.setName("idx_temp_ttl_hidden");
        customDef.setSparse(true);
        customDef.setHidden(true);
        customDef.setExpireAfterSeconds(120L);
        customDef.setKeys(List.of(key));

        MongoIndexProps customProps = new MongoIndexProps();
        customProps.setDefinitions(List.of(customDef));

        MongoIndexInitializer customInitializer = new MongoIndexInitializer(mongoTemplate, customProps);
        customInitializer.initializeMissingIndexes();

        IndexInfo created =
                mongoTemplate.indexOps(customCollection).getIndexInfo().stream()
                        .filter(idx -> "idx_temp_ttl_hidden".equals(idx.getName()))
                        .findFirst()
                        .orElseThrow();

        assertThat(created.isSparse()).isTrue();
        assertThat(created.isHidden()).isTrue();
        assertThat(created.getExpireAfter()).contains(Duration.ofSeconds(120));

        mongoTemplate.dropCollection(customCollection);
    }

    private void assertIndexExists(String collection, String indexName, boolean expectedUnique) {
        IndexInfo indexInfo =
                mongoTemplate.indexOps(collection).getIndexInfo().stream()
                        .filter(idx -> indexName.equals(idx.getName()))
                        .findFirst()
                        .orElseThrow(() ->
                                new AssertionError(
                                        "Expected index '"
                                                + indexName
                                                + "' missing on collection '"
                                                + collection
                                                + "'"));
        assertThat(indexInfo.isUnique()).isEqualTo(expectedUnique);
    }
}

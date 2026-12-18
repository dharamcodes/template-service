package com.example.app.common.mongo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.app.common.props.MongoIndexProps;
import com.example.app.common.props.mongo.MongoIndexDefinition;
import com.example.app.common.props.mongo.MongoIndexKey;
import java.util.List;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.CompoundIndexDefinition;
import org.springframework.data.mongodb.core.index.IndexField;
import org.springframework.data.mongodb.core.index.IndexInfo;
import org.springframework.data.mongodb.core.index.IndexOperations;

class MongoIndexInitializerTest {

    private MongoTemplate mongoTemplate;
    private IndexOperations indexOperations;

    @BeforeEach
    void setUp() {
        mongoTemplate = mock(MongoTemplate.class);
        indexOperations = mock(IndexOperations.class);
    }

    @Test
    @DisplayName("Should gracefully skip index initialization when disabled")
    void shouldSkipWhenDisabled() {
        MongoIndexProps props = new MongoIndexProps();
        props.setEnabled(false);

        MongoIndexInitializer initializer = new MongoIndexInitializer(mongoTemplate, props);
        assertThatCode(initializer::initializeMissingIndexes).doesNotThrowAnyException();

        verifyNoInteractions(mongoTemplate);
    }

    @Test
    @DisplayName("Should gracefully skip index initialization when definitions list is null or empty")
    void shouldSkipWhenDefinitionsEmptyOrNull() {
        MongoIndexProps emptyProps = new MongoIndexProps();
        MongoIndexInitializer emptyInitializer = new MongoIndexInitializer(mongoTemplate, emptyProps);
        assertThatCode(emptyInitializer::initializeMissingIndexes).doesNotThrowAnyException();

        MongoIndexProps nullProps = new MongoIndexProps();
        nullProps.setDefinitions(null);
        MongoIndexInitializer nullInitializer = new MongoIndexInitializer(mongoTemplate, nullProps);
        assertThatCode(nullInitializer::initializeMissingIndexes).doesNotThrowAnyException();

        verifyNoInteractions(mongoTemplate);
    }

    @Test
    @DisplayName(
            "Should create missing index with all configured options, detect drift, and skip duplicate definitions")
    void shouldCreateMissingIndexAndSkipExisting() {
        MongoIndexKey key1 = new MongoIndexKey();
        key1.setField("email");
        key1.setDirection("1");

        MongoIndexKey key2 = new MongoIndexKey();
        key2.setField("createdAt");
        key2.setDirection("DESC");

        MongoIndexDefinition missingDef = new MongoIndexDefinition();
        missingDef.setCollection("accountDetail");
        missingDef.setName("idx_email_created_ttl");
        missingDef.setUnique(true);
        missingDef.setSparse(true);
        missingDef.setHidden(true);
        missingDef.setExpireAfterSeconds(3600L);
        missingDef.setKeys(List.of(key1, key2));

        MongoIndexDefinition duplicateMissingDef = new MongoIndexDefinition();
        duplicateMissingDef.setCollection("accountDetail");
        duplicateMissingDef.setName("idx_email_created_ttl");
        duplicateMissingDef.setKeys(List.of(key1));

        MongoIndexDefinition driftedDef = new MongoIndexDefinition();
        driftedDef.setCollection("accountDetail");
        driftedDef.setName("uniq_account_identifier");
        driftedDef.setUnique(false); // existing is unique=true -> logs drift warning
        MongoIndexKey idKey = new MongoIndexKey();
        idKey.setField("identifier");
        driftedDef.setKeys(List.of(idKey));

        MongoIndexProps props = new MongoIndexProps();
        props.setDefinitions(List.of(driftedDef, missingDef, duplicateMissingDef));

        IndexInfo existingInfo =
                new IndexInfo(
                        List.of(IndexField.create("identifier", Sort.Direction.ASC)),
                        "uniq_account_identifier",
                        true,
                        false,
                        null);

        when(mongoTemplate.indexOps("accountDetail")).thenReturn(indexOperations);
        when(indexOperations.getIndexInfo()).thenReturn(List.of(existingInfo));

        MongoIndexInitializer initializer = new MongoIndexInitializer(mongoTemplate, props);
        initializer.initializeMissingIndexes();

        verify(indexOperations, times(1)).getIndexInfo();
        ArgumentCaptor<CompoundIndexDefinition> captor = ArgumentCaptor.forClass(CompoundIndexDefinition.class);
        verify(indexOperations, times(1)).createIndex(captor.capture());

        CompoundIndexDefinition created = captor.getValue();
        Document keys = created.getIndexKeys();
        assertThat(keys.getInteger("email")).isEqualTo(1);
        assertThat(keys.getInteger("createdAt")).isEqualTo(-1);

        Document options = created.getIndexOptions();
        assertThat(options.getString("name")).isEqualTo("idx_email_created_ttl");
        assertThat(options.getBoolean("unique")).isTrue();
        assertThat(options.getBoolean("sparse")).isTrue();
        assertThat(options.getBoolean("hidden")).isTrue();
        assertThat(options.get("expireAfterSeconds")).isEqualTo(3600L);
    }

    @Test
    @DisplayName("Should not invoke createIndex when all configured indexes already exist")
    void shouldSkipAllWhenAlreadyPresent() {
        MongoIndexKey key = new MongoIndexKey();
        key.setField("symbol");

        MongoIndexDefinition def = new MongoIndexDefinition();
        def.setCollection("securities");
        def.setName("idx_securities_symbol_exchange");
        def.setKeys(List.of(key));

        MongoIndexProps props = new MongoIndexProps();
        props.setDefinitions(List.of(def));

        IndexInfo existingInfo =
                new IndexInfo(
                        List.of(IndexField.create("symbol", Sort.Direction.ASC)),
                        "idx_securities_symbol_exchange",
                        false,
                        false,
                        null);

        when(mongoTemplate.indexOps("securities")).thenReturn(indexOperations);
        when(indexOperations.getIndexInfo()).thenReturn(List.of(existingInfo));

        MongoIndexInitializer initializer = new MongoIndexInitializer(mongoTemplate, props);
        initializer.initializeMissingIndexes();

        verify(indexOperations, times(1)).getIndexInfo();
        verify(indexOperations, never()).createIndex(any());
    }

    @Test
    @DisplayName("Should support partialFilter and fail fast on index drift when failOnDrift is enabled")
    void shouldSupportPartialFilterAndFailFastOnDrift() {
        MongoIndexKey emailKey = new MongoIndexKey();
        emailKey.setField("email");

        MongoIndexDefinition partialDef = new MongoIndexDefinition();
        partialDef.setCollection("accounts");
        partialDef.setName("uniq_account_active_email");
        partialDef.setUnique(true);
        partialDef.setPartialFilter(java.util.Map.of("isActive", true));
        partialDef.setKeys(List.of(emailKey));

        MongoIndexProps createProps = new MongoIndexProps();
        createProps.setDefinitions(List.of(partialDef));
        when(mongoTemplate.indexOps("accounts")).thenReturn(indexOperations);
        when(indexOperations.getIndexInfo()).thenReturn(List.of());

        new MongoIndexInitializer(mongoTemplate, createProps).initializeMissingIndexes();
        ArgumentCaptor<CompoundIndexDefinition> captor = ArgumentCaptor.forClass(CompoundIndexDefinition.class);
        verify(indexOperations).createIndex(captor.capture());
        assertThat(captor.getValue().getIndexOptions().get("partialFilterExpression")).isNotNull();

        // Drift with failOnDrift=true throws
        MongoIndexProps driftProps = new MongoIndexProps();
        driftProps.setFailOnDrift(true);
        driftProps.setDefinitions(List.of(partialDef));
        IndexInfo drifted =
                new IndexInfo(
                        List.of(IndexField.create("email", Sort.Direction.DESC)),
                        "uniq_account_active_email",
                        false,
                        true,
                        null);
        when(indexOperations.getIndexInfo()).thenReturn(List.of(drifted));

        MongoIndexInitializer failInitializer = new MongoIndexInitializer(mongoTemplate, driftProps);
        org.assertj.core.api.Assertions.assertThatThrownBy(failInitializer::initializeMissingIndexes)
                .hasCauseInstanceOf(com.example.app.exception.ServerException.class);
    }
}

package com.example.app.common.mongo;

import com.example.app.common.constant.IndexOption;
import com.example.app.common.props.MongoIndexProps;
import com.example.app.common.props.mongo.MongoIndexDefinition;
import com.example.app.common.props.mongo.MongoIndexKey;
import com.example.app.exception.ServerException;
import com.example.app.exception.constant.ErrorType;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.boot.context.event.ApplicationStartedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.CompoundIndexDefinition;
import org.springframework.data.mongodb.core.index.IndexField;
import org.springframework.data.mongodb.core.index.IndexInfo;
import org.springframework.data.mongodb.core.index.IndexOperations;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class MongoIndexInitializer {

    private final MongoTemplate mongoTemplate;
    private final MongoIndexProps mongoIndexProps;

    @EventListener(ApplicationStartedEvent.class)
    public void initializeMissingIndexes() {
        if (!mongoIndexProps.isEnabled()) {
            log.info("MongoDB YAML index initialization is disabled; skipping.");
            return;
        }

        List<MongoIndexDefinition> definitions = mongoIndexProps.getDefinitions();
        if (definitions == null || definitions.isEmpty()) {
            log.info("No MongoDB indexes configured; skipping index initialization.");
            return;
        }

        log.info("Checking {} configured MongoDB index definitions across collections...", definitions.size());
        Map<String, List<MongoIndexDefinition>> definitionsByCollection =
                definitions.stream().collect(Collectors.groupingBy(def -> def.getCollection().trim()));

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            CompletableFuture<?>[] tasks =
                    definitionsByCollection.entrySet().stream()
                            .map(entry ->
                                    CompletableFuture.runAsync(
                                            () -> ensureCollectionIndexes(entry.getKey(), entry.getValue()), executor))
                            .toArray(CompletableFuture[]::new);
            CompletableFuture.allOf(tasks).join();
        }
        log.info("MongoDB index initialization completed.");
    }

    private void ensureCollectionIndexes(String collection, List<MongoIndexDefinition> definitions) {
        IndexOperations indexOps = mongoTemplate.indexOps(collection);
        Map<String, IndexInfo> existingByName =
                indexOps.getIndexInfo().stream()
                        .collect(Collectors.toMap(IndexInfo::getName, Function.identity(), (first, _) -> first));
        Set<String> seenNames = new HashSet<>(existingByName.keySet());

        for (MongoIndexDefinition definition : definitions) {
            String indexName = definition.getName().trim();
            IndexInfo existing = existingByName.get(indexName);
            if (existing != null) {
                verifyNoDrift(collection, indexName, existing, definition);
                continue;
            }
            if (seenNames.add(indexName)) {
                indexOps.createIndex(toCompoundIndexDefinition(definition, indexName));
                log.info("Created missing MongoDB index '{}' on collection '{}'.", indexName, collection);
            }
        }
    }

    private void verifyNoDrift(
            String collection, String indexName, IndexInfo existing, MongoIndexDefinition definition) {
        List<String> drifts = new ArrayList<>();
        if (existing.isUnique() != definition.isUnique()) {
            drifts.add("unique=" + existing.isUnique() + " vs configured " + definition.isUnique());
        }
        if (existing.isSparse() != definition.isSparse()) {
            drifts.add("sparse=" + existing.isSparse() + " vs configured " + definition.isSparse());
        }
        Duration configuredTtl =
                definition.getExpireAfterSeconds() != null
                        ? Duration.ofSeconds(definition.getExpireAfterSeconds())
                        : null;
        Duration existingTtl = existing.getExpireAfter().orElse(null);
        if (!Objects.equals(existingTtl, configuredTtl)) {
            drifts.add("ttl=" + existingTtl + " vs configured " + configuredTtl);
        }
        if (!matchesKeys(existing.getIndexFields(), definition.getKeys())) {
            drifts.add("keys mismatch");
        }
        if (!drifts.isEmpty()) {
            String summary = String.join("; ", drifts);
            log.warn("MongoDB index drift detected for '{}' on '{}': {}", indexName, collection, summary);
            if (mongoIndexProps.isFailOnDrift()) {
                throw new ServerException(
                        ErrorType.INTERNAL_ERROR,
                        "MongoDB index drift detected for '" + indexName + "' on '" + collection + "': " + summary);
            }
        }
    }

    private static boolean matchesKeys(List<IndexField> existingFields, List<MongoIndexKey> configuredKeys) {
        if (existingFields == null || configuredKeys == null) {
            return true;
        }
        if (existingFields.isEmpty()) {
            return true;
        }
        if (existingFields.size() != configuredKeys.size()) {
            return false;
        }
        for (int i = 0; i < configuredKeys.size(); i++) {
            IndexField existing = existingFields.get(i);
            MongoIndexKey expected = configuredKeys.get(i);
            if (!Objects.equals(existing.getKey(), expected.getField().trim())) {
                return false;
            }
            if (expected.resolveDirectionValue() instanceof Integer dirInt && existing.getDirection() != null) {
                Sort.Direction expectedDir = dirInt >= 0 ? Sort.Direction.ASC : Sort.Direction.DESC;
                if (existing.getDirection() != expectedDir) {
                    return false;
                }
            }
        }
        return true;
    }

    private CompoundIndexDefinition toCompoundIndexDefinition(MongoIndexDefinition definition, String indexName) {
        Document keys = new Document();
        definition.getKeys().forEach(key -> keys.append(key.getField().trim(), key.resolveDirectionValue()));

        CompoundIndexDefinition indexDefinition = new CompoundIndexDefinition(keys);
        indexDefinition.named(indexName);
        for (IndexOption option : IndexOption.values()) {
            option.applyIfEnabled(definition, indexDefinition);
        }
        return indexDefinition;
    }
}

package com.example.app.common.constant;

import com.example.app.common.props.mongo.MongoIndexDefinition;
import java.time.Duration;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.data.mongodb.core.index.CompoundIndexDefinition;
import org.springframework.data.mongodb.core.index.PartialIndexFilter;

/** Extensible enum-strategy registry mapping declarative YAML index options onto MongoDB definitions. */
@RequiredArgsConstructor
public enum IndexOption {
    UNIQUE(MongoIndexDefinition::isUnique, (def, idx) -> idx.unique()),
    SPARSE(MongoIndexDefinition::isSparse, (def, idx) -> idx.sparse()),
    HIDDEN(MongoIndexDefinition::isHidden, (def, idx) -> idx.hidden()),
    EXPIRE_AFTER(
            def -> def.getExpireAfterSeconds() != null,
            (def, idx) -> idx.expire(Duration.ofSeconds(def.getExpireAfterSeconds()))),
    PARTIAL_FILTER(
            def -> def.getPartialFilter() != null && !def.getPartialFilter().isEmpty(),
            (def, idx) -> idx.partial(PartialIndexFilter.of(new Document(def.getPartialFilter()))));

    private final Predicate<MongoIndexDefinition> enabled;
    private final BiConsumer<MongoIndexDefinition, CompoundIndexDefinition> applier;

    public void applyIfEnabled(MongoIndexDefinition definition, CompoundIndexDefinition indexDefinition) {
        if (enabled.test(definition)) {
            applier.accept(definition, indexDefinition);
        }
    }
}

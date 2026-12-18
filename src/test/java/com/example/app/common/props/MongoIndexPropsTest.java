package com.example.app.common.props;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.app.common.props.mongo.MongoIndexDefinition;
import com.example.app.common.props.mongo.MongoIndexKey;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class MongoIndexPropsTest {

    private Validator validator;

    @BeforeEach
    void setUp() {
        ValidatorFactory factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @Test
    @DisplayName("Should initialize with valid default properties")
    void shouldInitializeWithValidDefaults() {
        MongoIndexProps props = new MongoIndexProps();

        assertThat(props.isEnabled()).isTrue();
        assertThat(props.getDefinitions()).isEmpty();
        assertThat(props.isUniqueDefinitions()).isTrue();
        assertThat(validator.validate(props)).isEmpty();
    }

    @Test
    @DisplayName("Should resolve supported MongoDB index directions")
    void shouldResolveSupportedDirections() {
        assertDirectionResolves(null, 1);
        assertDirectionResolves("  ", 1);
        assertDirectionResolves("1", 1);
        assertDirectionResolves("ASC", 1);
        assertDirectionResolves("ascending", 1);
        assertDirectionResolves("-1", -1);
        assertDirectionResolves("DESC", -1);
        assertDirectionResolves("descending", -1);
        assertDirectionResolves("text", "text");
        assertDirectionResolves("2DSPHERE", "2dsphere");
        assertDirectionResolves("2d", "2d");
        assertDirectionResolves("hashed", "hashed");
    }

    @Test
    @DisplayName("Should reject unsupported MongoDB index direction")
    void shouldRejectUnsupportedDirection() {
        MongoIndexKey key = new MongoIndexKey();
        key.setField("symbol");
        key.setDirection("invalid_dir");

        assertThat(key.isDirectionValid()).isFalse();
        assertThatThrownBy(key::resolveDirectionValue)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported MongoDB index direction");
        assertThat(validator.validate(key)).isNotEmpty();
    }

    @Test
    @DisplayName("Should detect validation errors for invalid definition fields")
    void shouldDetectValidationErrors() {
        MongoIndexDefinition def = new MongoIndexDefinition();
        def.setCollection("  ");
        def.setName("");
        def.setExpireAfterSeconds(-5L);
        def.setKeys(List.of());

        MongoIndexProps props = new MongoIndexProps();
        props.setDefinitions(List.of(def));

        var violations = validator.validate(props);
        assertThat(violations).hasSizeGreaterThanOrEqualTo(4);
    }

    @Test
    @DisplayName("Should detect duplicate index definitions for same collection and name")
    void shouldDetectDuplicateDefinitions() {
        MongoIndexKey key = new MongoIndexKey();
        key.setField("symbol");

        MongoIndexDefinition first = new MongoIndexDefinition();
        first.setCollection("candles");
        first.setName("idx_symbol");
        first.setKeys(List.of(key));

        MongoIndexDefinition second = new MongoIndexDefinition();
        second.setCollection(" candles ");
        second.setName(" idx_symbol ");
        second.setKeys(List.of(key));

        MongoIndexProps props = new MongoIndexProps();
        props.setDefinitions(List.of(first, second));

        assertThat(props.isUniqueDefinitions()).isFalse();
        assertThat(validator.validate(props))
                .anyMatch(v -> v.getMessage().contains("Duplicate MongoDB index definition"));
    }

    @Test
    @DisplayName("Should handle null definitions and partial definitions cleanly in uniqueness check")
    void shouldHandleNullsInUniquenessCheck() {
        MongoIndexProps props = new MongoIndexProps();
        props.setDefinitions(null);
        assertThat(props.isUniqueDefinitions()).isTrue();

        MongoIndexDefinition missingCollection = new MongoIndexDefinition();
        missingCollection.setName("idx_only_name");

        MongoIndexDefinition missingName = new MongoIndexDefinition();
        missingName.setCollection("candles");

        List<MongoIndexDefinition> listWithNull = new ArrayList<>();
        listWithNull.add(null);
        listWithNull.add(missingCollection);
        listWithNull.add(missingName);
        props.setDefinitions(listWithNull);

        assertThat(props.isUniqueDefinitions()).isTrue();
    }

    private void assertDirectionResolves(String input, Object expected) {
        MongoIndexKey key = new MongoIndexKey();
        key.setField("testField");
        key.setDirection(input);

        assertThat(key.isDirectionValid()).isTrue();
        assertThat(key.resolveDirectionValue()).isEqualTo(expected);
        assertThat(validator.validate(key)).isEmpty();
    }
}

package com.example.app.common.props;

import com.example.app.common.props.mongo.MongoIndexDefinition;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Data
@Validated
@ConfigurationProperties(prefix = "app.mongodb.index")
public class MongoIndexProps {

    private boolean enabled = true;

    private boolean failOnDrift = false;

    private List<@Valid MongoIndexDefinition> definitions = new ArrayList<>();

    @AssertTrue(message = "Duplicate MongoDB index definition (collection + name) found")
    public boolean isUniqueDefinitions() {
        if (definitions == null || definitions.isEmpty()) {
            return true;
        }
        Set<String> seen = new HashSet<>();
        for (MongoIndexDefinition definition : definitions) {
            if (definition == null || definition.getCollection() == null || definition.getName() == null) {
                continue;
            }
            String key = definition.getCollection().trim() + "::" + definition.getName().trim();
            if (!seen.add(key)) {
                return false;
            }
        }
        return true;
    }
}

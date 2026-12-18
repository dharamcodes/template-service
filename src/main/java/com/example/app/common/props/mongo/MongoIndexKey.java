package com.example.app.common.props.mongo;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import java.util.Locale;
import lombok.Data;
import org.springframework.util.StringUtils;

@Data
public class MongoIndexKey {

    @NotBlank(message = "MongoDB index key field must not be blank")
    private String field;

    private String direction = "1";

    @AssertTrue(message = "MongoDB index direction must be one of: 1, -1, ASC, DESC, text, 2dsphere, 2d, hashed")
    public boolean isDirectionValid() {
        return tryResolveDirection() != null;
    }

    public Object resolveDirectionValue() {
        Object resolved = tryResolveDirection();
        if (resolved == null) {
            throw new IllegalArgumentException("Unsupported MongoDB index direction: " + direction);
        }
        return resolved;
    }

    private Object tryResolveDirection() {
        if (!StringUtils.hasText(direction)) {
            return 1;
        }
        String normalized = direction.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "1", "asc", "ascending" -> 1;
            case "-1", "desc", "descending" -> -1;
            case "text", "2dsphere", "2d", "hashed" -> normalized;
            default -> null;
        };
    }
}

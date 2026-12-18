package com.example.app.common.props.mongo;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Data;

@Data
public class MongoIndexDefinition {

    @NotBlank(message = "MongoDB index collection must not be blank")
    private String collection;

    @NotBlank(message = "MongoDB index name must not be blank")
    private String name;

    private boolean unique;

    private boolean sparse;

    private boolean hidden;

    @Min(value = 0, message = "expireAfterSeconds must be non-negative")
    private Long expireAfterSeconds;

    private Map<String, Object> partialFilter = new LinkedHashMap<>();

    @NotEmpty(message = "MongoDB index keys must not be empty")
    private List<@Valid MongoIndexKey> keys = new ArrayList<>();
}

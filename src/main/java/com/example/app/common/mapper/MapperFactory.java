package com.example.app.common.mapper;

import com.example.app.exception.ServerException;
import com.example.app.exception.constant.ErrorType;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class MapperFactory<T> {

    private final Map<MapperType, BaseMapper<?, ?, ?>> mappers;

    public MapperFactory(List<BaseMapper<?, ?, ?>> mapperList) {
        EnumMap<MapperType, BaseMapper<?, ?, ?>> registry = new EnumMap<>(MapperType.class);
        if (mapperList != null) {
            for (BaseMapper<?, ?, ?> mapper : mapperList) {
                if (mapper != null && mapper.getType() != null) {
                    registry.put(mapper.getType(), mapper);
                }
            }
        }
        this.mappers = Collections.unmodifiableMap(registry);
    }

    @SuppressWarnings("unchecked")
    public T getMapper(MapperType mapperType) {
        if (mapperType == null || !mappers.containsKey(mapperType)) {
            throw new ServerException(ErrorType.MAPPER_NOT_FOUND);
        }
        return (T) mappers.get(mapperType);
    }
}

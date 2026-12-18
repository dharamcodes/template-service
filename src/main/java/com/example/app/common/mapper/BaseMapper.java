package com.example.app.common.mapper;

import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

public interface BaseMapper<Entity, Request, Response> {

    @Mapping(target = "id", ignore = true)
    Entity requestToEntity(Request request);

    Response entityToResponse(Entity entity);

    Request entityToRequest(Entity entity);

    @Mapping(target = "id", ignore = true)
    void merge(Request request, @MappingTarget Entity entity);

    MapperType getType();
}

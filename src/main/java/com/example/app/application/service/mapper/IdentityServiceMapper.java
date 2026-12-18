package com.example.app.application.service.mapper;

import com.example.app.common.config.DefaultMapperConfig;
import com.example.app.common.mapper.BaseMapper;
import com.example.app.common.mapper.MapperType;
import com.example.app.security.model.entity.IdentityEntity;
import com.example.app.security.model.request.IdentityRequest;
import com.example.app.security.model.request.UpdateIdentityRequest;
import com.example.app.security.model.response.IdentityResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

@Mapper(config = DefaultMapperConfig.class)
public interface IdentityServiceMapper extends BaseMapper<IdentityEntity, IdentityRequest, IdentityResponse> {

    @Override
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "tokenVersion", ignore = true)
    @Mapping(target = "identifiers", ignore = true)
    IdentityEntity requestToEntity(IdentityRequest request);

    @Override
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "tokenVersion", ignore = true)
    @Mapping(target = "userName", ignore = true)
    @Mapping(target = "password", ignore = true)
    @Mapping(target = "role", ignore = true)
    @Mapping(target = "isActive", ignore = true)
    @Mapping(target = "identifiers", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    void merge(IdentityRequest request, @MappingTarget IdentityEntity entity);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "tokenVersion", ignore = true)
    @Mapping(target = "userName", ignore = true)
    @Mapping(target = "password", ignore = true)
    @Mapping(target = "role", ignore = true)
    @Mapping(target = "isActive", ignore = true)
    @Mapping(target = "identifiers", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    void mergeUpdate(UpdateIdentityRequest request, @MappingTarget IdentityEntity entity);

    @Override
    default MapperType getType() {
        return MapperType.AUTH_MAPPER;
    }
}

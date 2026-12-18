package com.example.app.application.service.mapper;

import com.example.app.common.config.DefaultMapperConfig;
import com.example.app.common.mapper.BaseMapper;
import com.example.app.common.mapper.MapperType;
import com.example.app.security.model.entity.AccountEntity;
import com.example.app.security.model.request.AccountRequest;
import com.example.app.security.model.response.AccountResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

@Mapper(config = DefaultMapperConfig.class)
public interface AccountServiceMapper extends BaseMapper<AccountEntity, AccountRequest, AccountResponse> {

    @Override
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "identifier", ignore = true)
    @Mapping(target = "isActive", ignore = true)
    AccountEntity requestToEntity(AccountRequest request);

    @Override
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "identifier", ignore = true)
    @Mapping(target = "isActive", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    void merge(AccountRequest request, @MappingTarget AccountEntity entity);

    @Override
    default MapperType getType() {
        return MapperType.ACCOUNT_MAPPER;
    }
}

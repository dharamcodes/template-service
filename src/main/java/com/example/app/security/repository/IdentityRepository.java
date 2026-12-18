package com.example.app.security.repository;

import com.example.app.security.constant.RoleType;
import com.example.app.security.model.entity.IdentityEntity;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface IdentityRepository extends MongoRepository<IdentityEntity, String> {

    IdentityEntity findByUserName(String userName);

    long countByRoleAndIsActive(RoleType role, boolean isActive);
}

package com.example.app.security.repository;

import com.example.app.security.model.entity.AccountEntity;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface AccountRepository extends MongoRepository<AccountEntity, String> {
    AccountEntity findByIdentifier(String identifier);

    AccountEntity findByEmailAndIsActive(String email, boolean active);
}

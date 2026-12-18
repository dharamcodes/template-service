package com.example.app.security.repository;

import com.example.app.security.model.entity.PasswordResetTokenEntity;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface PasswordResetTokenRepository extends MongoRepository<PasswordResetTokenEntity, String> {

    void deleteByUserName(String userName);
}

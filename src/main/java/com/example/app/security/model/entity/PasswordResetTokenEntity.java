package com.example.app.security.model.entity;

import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/** Single-use, SHA-256-hashed password-reset token record backed by a MongoDB TTL index. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "password_reset_tokens")
public class PasswordResetTokenEntity {

    @Id private String id;

    private String userName;

    @ToString.Exclude private String tokenHash;

    private Instant expiresAt;
    private boolean used;
    private Instant createdAt;
}

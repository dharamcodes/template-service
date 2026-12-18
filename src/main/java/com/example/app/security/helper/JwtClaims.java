package com.example.app.security.helper;

import java.time.Instant;

/** Immutable parsed payload claims of a verified HS256 JWT. */
public record JwtClaims(
        String id,
        String issuer,
        String subject,
        Instant issuedAt,
        Instant notBefore,
        Instant expiration,
        String tokenType,
        Long tokenVersion,
        String role) {}

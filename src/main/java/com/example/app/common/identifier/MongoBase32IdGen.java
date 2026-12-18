package com.example.app.common.identifier;

import java.security.SecureRandom;
import org.springframework.stereotype.Component;

/**
 * Generates URL-safe, non-enumerable Crockford Base32 identifiers prefixed with {@code A4U} using a cryptographically
 * strong random number generator.
 */
@Component
public class MongoBase32IdGen {

    private static final String PREFIX = "A4U";
    private static final char[] CROCKFORD_BASE32 = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".toCharArray();
    private static final int RANDOM_TOKEN_LENGTH = 16;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    public String generateId() {
        StringBuilder sb = new StringBuilder(PREFIX.length() + RANDOM_TOKEN_LENGTH);
        sb.append(PREFIX);
        for (int i = 0; i < RANDOM_TOKEN_LENGTH; i++) {
            sb.append(CROCKFORD_BASE32[SECURE_RANDOM.nextInt(CROCKFORD_BASE32.length)]);
        }
        return sb.toString();
    }
}

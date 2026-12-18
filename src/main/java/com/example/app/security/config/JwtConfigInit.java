package com.example.app.security.config;

import com.example.app.exception.ServerException;
import com.example.app.exception.constant.ErrorType;
import com.example.app.security.helper.JwtTokenHelper;
import jakarta.annotation.PostConstruct;
import java.util.Base64;
import java.util.Set;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Initializes {@link JwtTokenHelper} from externalized configuration and enforces fail-closed key validation in all
 * non-local/test environments.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JwtConfigInit {

    private static final int MIN_HMAC_KEY_BYTES = 32;
    private static final Profiles NON_PROD_PROFILES = Profiles.of("dev", "local", "test");
    private static final Set<String> KNOWN_INSECURE_SECRETS =
            Set.of("defaultTemplateDevJwtSecretForDeployAndLocal1234567890");

    private final JwtProperties jwtProperties;
    private final Environment environment;

    @PostConstruct
    public void initialize() {
        SecretKey signingKey = resolveSigningKey();
        JwtTokenHelper.configure(signingKey, jwtProperties.expirationMinutes(), jwtProperties.resetPasswordExpiry());
    }

    private SecretKey resolveSigningKey() {
        boolean isLocalOrTest = environment.acceptsProfiles(NON_PROD_PROFILES);
        String configuredSecret = jwtProperties.secret();
        if (StringUtils.hasText(configuredSecret)) {
            String trimmed = configuredSecret.trim();
            if (!isLocalOrTest && KNOWN_INSECURE_SECRETS.contains(trimmed)) {
                throw new ServerException(
                        ErrorType.INTERNAL_ERROR,
                        "JWT_SECRET must not use a known placeholder or development secret outside dev/test profiles");
            }
            byte[] keyBytes = decodeBase64Secret(trimmed);
            if (keyBytes.length < MIN_HMAC_KEY_BYTES) {
                throw new ServerException(
                        ErrorType.INTERNAL_ERROR,
                        "app.security.jwt.secret must decode to at least 256 bits (32 bytes)");
            }
            return new SecretKeySpec(keyBytes, JwtTokenHelper.HMAC_ALGORITHM);
        }

        if (!isLocalOrTest) {
            throw new ServerException(
                    ErrorType.INTERNAL_ERROR,
                    "JWT_SECRET (app.security.jwt.secret) must be explicitly configured outside dev/local/test profiles");
        }

        log.warn("JWT_SECRET not configured; generating ephemeral HS256 signing key for dev/test runtime");
        return JwtTokenHelper.generateHmacKey();
    }

    private static byte[] decodeBase64Secret(String secret) {
        try {
            return Base64.getDecoder().decode(secret);
        } catch (IllegalArgumentException _) {
            throw new ServerException(ErrorType.INTERNAL_ERROR, "app.security.jwt.secret must be valid Base64");
        }
    }
}

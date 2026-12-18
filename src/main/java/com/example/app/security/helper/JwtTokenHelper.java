package com.example.app.security.helper;

import com.example.app.exception.AppException;
import com.example.app.exception.constant.ErrorType;
import com.example.app.security.constant.RoleType;
import com.example.app.security.constant.TokenType;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import lombok.experimental.UtilityClass;
import org.springframework.security.core.userdetails.UserDetails;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Utility for generating, parsing, and validating compact RFC 7519 HS256 JWT access and password-reset tokens using
 * standard JDK cryptography (constant-time HMAC-SHA256 verification before JSON parsing, zero compression support).
 */
@UtilityClass
public class JwtTokenHelper {

    public static final String ISSUER = "template-service";
    public static final String AUDIENCE = "template-client";
    public static final String TOKEN_TYPE_CLAIM = "typ";
    public static final String TOKEN_VERSION_CLAIM = "ver";
    public static final String ROLE_CLAIM = "role";
    public static final int MAX_TOKEN_LENGTH = 4096;
    public static final int MIN_HMAC_KEY_BYTES = 32;
    public static final String HMAC_ALGORITHM = "HmacSHA256";

    private static final String JWT_ALGORITHM = "HS256";
    private static final String JWT_HEADER_TYPE = "JWT";
    private static final long DEFAULT_EXPIRATION_MINUTES = 60L;
    private static final long DEFAULT_RESET_EXPIRATION_MINUTES = 15L;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder URL_DECODER = Base64.getUrlDecoder();
    private static final String ENCODED_HS256_HEADER =
            URL_ENCODER.encodeToString("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
    private static final JsonMapper JSON_MAPPER =
            JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();

    private static final AtomicReference<SecretKey> SIGNING_KEY = new AtomicReference<>(generateHmacKey());
    private static volatile long expirationMinutes = DEFAULT_EXPIRATION_MINUTES;
    private static volatile long resetPasswordExpiry = DEFAULT_RESET_EXPIRATION_MINUTES;

    /** Generates a cryptographically strong 256-bit HS256 signing key. */
    public static SecretKey generateHmacKey() {
        byte[] keyBytes = new byte[MIN_HMAC_KEY_BYTES];
        SECURE_RANDOM.nextBytes(keyBytes);
        return new SecretKeySpec(keyBytes, HMAC_ALGORITHM);
    }

    /**
     * Configures the active HMAC signing key and token lifetimes at application startup.
     *
     * @param secretKey signing key (>= 256 bits)
     * @param accessTtlMinutes access token lifetime in minutes
     * @param resetTtlMinutes password-reset token lifetime in minutes
     */
    public static void configure(SecretKey secretKey, long accessTtlMinutes, long resetTtlMinutes) {
        Objects.requireNonNull(secretKey, "Signing key must not be null");
        byte[] encoded = secretKey.getEncoded();
        if (encoded == null || encoded.length < MIN_HMAC_KEY_BYTES) {
            throw new IllegalArgumentException("Signing key must be at least 256 bits (32 bytes)");
        }
        if (accessTtlMinutes < 1 || resetTtlMinutes < 1) {
            throw new IllegalArgumentException("JWT TTL minutes must be positive");
        }
        SIGNING_KEY.set(new SecretKeySpec(encoded, HMAC_ALGORITHM));
        expirationMinutes = accessTtlMinutes;
        resetPasswordExpiry = resetTtlMinutes;
    }

    public static long getResetPasswordExpiryMinutes() {
        return resetPasswordExpiry;
    }

    public String generateAccessToken(String userName, RoleType role, long tokenVersion) {
        Map<String, Object> claims = new HashMap<>();
        claims.put(ROLE_CLAIM, role != null ? role.getValue() : RoleType.APP_USER.getValue());
        claims.put(TOKEN_VERSION_CLAIM, tokenVersion);
        return buildToken(userName, claims, TokenType.ACCESS, UUID.randomUUID().toString(), expirationMinutes);
    }

    public String generateToken(String userName, Map<String, String> claims) {
        Map<String, Object> safeClaims = claims != null ? new HashMap<>(claims) : new HashMap<>();
        safeClaims.putIfAbsent(TOKEN_VERSION_CLAIM, 0L);
        return buildToken(userName, safeClaims, TokenType.ACCESS, UUID.randomUUID().toString(), expirationMinutes);
    }

    public String generateResetPasswordToken(String userName, String jti) {
        String tokenId = (jti != null && !jti.isBlank()) ? jti : UUID.randomUUID().toString();
        return buildToken(userName, Map.of(), TokenType.PASSWORD_RESET, tokenId, resetPasswordExpiry);
    }

    private String buildToken(
            String userName, Map<String, Object> claims, TokenType tokenType, String jti, long ttlMinutes) {
        long nowSeconds = Instant.now().getEpochSecond();
        Map<String, Object> payload = new LinkedHashMap<>();
        if (claims != null) {
            payload.putAll(claims);
        }
        payload.put(TOKEN_TYPE_CLAIM, tokenType.getValue());
        payload.put("jti", jti);
        payload.put("iss", ISSUER);
        payload.put("aud", AUDIENCE);
        if (userName != null) {
            payload.put("sub", userName);
        }
        payload.put("iat", nowSeconds);
        payload.put("nbf", nowSeconds);
        payload.put("exp", nowSeconds + (ttlMinutes * 60L));

        byte[] payloadBytes = JSON_MAPPER.writeValueAsBytes(payload);
        String signingInput = ENCODED_HS256_HEADER + "." + URL_ENCODER.encodeToString(payloadBytes);
        byte[] signature = computeHmacSha256(signingInput, SIGNING_KEY.get());
        return signingInput + "." + URL_ENCODER.encodeToString(signature);
    }

    public String extractUsername(String token) {
        return getTokenBody(token).subject();
    }

    public boolean validateToken(String token, UserDetails userDetails) {
        JwtClaims claims = getTokenBody(token);
        return validateToken(claims, userDetails);
    }

    /** Validates already-parsed JWT claims against the loaded {@link UserDetails}. */
    public boolean validateToken(JwtClaims claims, UserDetails userDetails) {
        if (claims == null || userDetails == null) {
            return false;
        }
        String username = claims.subject();
        Instant expiration = claims.expiration();
        Instant notBefore = claims.notBefore();
        Instant now = Instant.now();
        if (username == null
                || !username.equals(userDetails.getUsername())
                || expiration == null
                || !expiration.isAfter(now)
                || (notBefore != null && notBefore.isAfter(now))
                || !userDetails.isEnabled()) {
            return false;
        }
        if (TokenType.ACCESS.getValue().equals(claims.tokenType())
                && userDetails instanceof VersionedUserDetails versioned) {
            Long tokenVersion = claims.tokenVersion();
            return tokenVersion != null && tokenVersion == versioned.tokenVersion();
        }
        return true;
    }

    public JwtClaims getTokenBody(String token) {
        if (token == null || token.isBlank() || token.length() > MAX_TOKEN_LENGTH) {
            throw new AppException(ErrorType.INVALID_TOKEN);
        }

        int firstDot = token.indexOf('.');
        int secondDot = firstDot > 0 ? token.indexOf('.', firstDot + 1) : -1;
        if (firstDot <= 0
                || secondDot <= firstDot + 1
                || secondDot >= token.length() - 1
                || token.indexOf('.', secondDot + 1) != -1) {
            throw new AppException(ErrorType.INVALID_TOKEN);
        }

        String headerSegment = token.substring(0, firstDot);
        String payloadSegment = token.substring(firstDot + 1, secondDot);
        String signatureSegment = token.substring(secondDot + 1);
        String signingInput = token.substring(0, secondDot);

        verifySignature(signingInput, signatureSegment);
        verifyHeader(parseJsonObject(decodeBase64Url(headerSegment)));
        return parseAndValidatePayload(parseJsonObject(decodeBase64Url(payloadSegment)));
    }

    private static void verifySignature(String signingInput, String signatureSegment) {
        byte[] providedSignature = decodeBase64Url(signatureSegment);
        byte[] expectedSignature = computeHmacSha256(signingInput, SIGNING_KEY.get());
        if (!MessageDigest.isEqual(expectedSignature, providedSignature)) {
            throw new AppException(ErrorType.INVALID_TOKEN);
        }
    }

    private static void verifyHeader(JsonNode headerNode) {
        JsonNode algNode = headerNode.get("alg");
        if (algNode == null || !algNode.isString() || !JWT_ALGORITHM.equals(algNode.asString())) {
            throw new AppException(ErrorType.INVALID_TOKEN);
        }
        // Explicitly reject compressed (zip), encrypted (enc), and critical-extension (crit) headers
        if (headerNode.has("zip") || headerNode.has("enc") || headerNode.has("crit")) {
            throw new AppException(ErrorType.INVALID_TOKEN);
        }
        JsonNode typNode = headerNode.get("typ");
        if (typNode != null && (!typNode.isString() || !JWT_HEADER_TYPE.equalsIgnoreCase(typNode.asString()))) {
            throw new AppException(ErrorType.INVALID_TOKEN);
        }
    }

    private static JwtClaims parseAndValidatePayload(JsonNode payloadNode) {
        String issuer = readOptionalString(payloadNode, "iss");
        if (!ISSUER.equals(issuer) || !hasRequiredAudience(payloadNode.get("aud"))) {
            throw new AppException(ErrorType.INVALID_TOKEN);
        }

        Instant expiration = readNumericDate(payloadNode, "exp");
        Instant notBefore = readNumericDate(payloadNode, "nbf");
        Instant issuedAt = readNumericDate(payloadNode, "iat");
        Instant now = Instant.now();

        if (expiration == null) {
            throw new AppException(ErrorType.INVALID_TOKEN);
        }
        if (!expiration.isAfter(now)) {
            throw new AppException(ErrorType.SESSION_EXPIRED);
        }
        if (notBefore != null && notBefore.isAfter(now)) {
            throw new AppException(ErrorType.INVALID_TOKEN);
        }

        return new JwtClaims(
                readOptionalString(payloadNode, "jti"),
                issuer,
                readOptionalString(payloadNode, "sub"),
                issuedAt,
                notBefore,
                expiration,
                readOptionalString(payloadNode, TOKEN_TYPE_CLAIM),
                readOptionalLong(payloadNode, TOKEN_VERSION_CLAIM),
                readOptionalString(payloadNode, ROLE_CLAIM));
    }

    private static boolean hasRequiredAudience(JsonNode audNode) {
        if (audNode == null) {
            return false;
        }
        if (audNode.isString()) {
            return AUDIENCE.equals(audNode.asString());
        }
        if (audNode.isArray()) {
            for (JsonNode entry : audNode) {
                if (entry.isString() && AUDIENCE.equals(entry.asString())) {
                    return true;
                }
            }
        }
        return false;
    }

    private static JsonNode parseJsonObject(byte[] jsonBytes) {
        try {
            JsonNode node = JSON_MAPPER.readTree(jsonBytes);
            if (node == null || !node.isObject()) {
                throw new AppException(ErrorType.INVALID_TOKEN);
            }
            return node;
        } catch (JacksonException _) {
            throw new AppException(ErrorType.INVALID_TOKEN);
        }
    }

    private static byte[] decodeBase64Url(String segment) {
        if (!isValidUnpaddedBase64Url(segment)) {
            throw new AppException(ErrorType.INVALID_TOKEN);
        }
        try {
            return URL_DECODER.decode(segment);
        } catch (IllegalArgumentException _) {
            throw new AppException(ErrorType.INVALID_TOKEN);
        }
    }

    private static boolean isValidUnpaddedBase64Url(String segment) {
        for (int i = 0; i < segment.length(); i++) {
            char c = segment.charAt(i);
            boolean valid =
                    (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-' || c == '_';
            if (!valid) {
                return false;
            }
        }
        return true;
    }

    private static String readOptionalString(JsonNode node, String fieldName) {
        JsonNode field = node.get(fieldName);
        if (field == null || field.isNull()) {
            return null;
        }
        if (!field.isString()) {
            throw new AppException(ErrorType.INVALID_TOKEN);
        }
        return field.asString();
    }

    private static Instant readNumericDate(JsonNode node, String fieldName) {
        Long epochSeconds = readOptionalLong(node, fieldName);
        return epochSeconds != null ? Instant.ofEpochSecond(epochSeconds) : null;
    }

    private static Long readOptionalLong(JsonNode node, String fieldName) {
        JsonNode field = node.get(fieldName);
        if (field == null || field.isNull()) {
            return null;
        }
        if (!field.isIntegralNumber()) {
            throw new AppException(ErrorType.INVALID_TOKEN);
        }
        return field.asLong();
    }

    private static byte[] computeHmacSha256(String signingInput, SecretKey key) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(key);
            return mac.doFinal(signingInput.getBytes(StandardCharsets.US_ASCII));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to compute HMAC-SHA256 JWT signature", ex);
        }
    }
}

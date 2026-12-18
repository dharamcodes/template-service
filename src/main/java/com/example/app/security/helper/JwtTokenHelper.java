package com.example.app.security.helper;

import com.example.app.exception.AppException;
import com.example.app.exception.constant.ErrorType;
import com.example.app.security.constant.RoleType;
import com.example.app.security.constant.TokenType;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import javax.crypto.SecretKey;
import lombok.experimental.UtilityClass;
import org.springframework.security.core.userdetails.UserDetails;

/** Utility for generating, parsing, and validating HS256 JWT access and password-reset tokens. */
@UtilityClass
public class JwtTokenHelper {

    public static final String ISSUER = "template-service";
    public static final String AUDIENCE = "template-client";
    public static final String TOKEN_TYPE_CLAIM = "typ";
    public static final String TOKEN_VERSION_CLAIM = "ver";
    public static final String ROLE_CLAIM = "role";
    public static final int MAX_TOKEN_LENGTH = 4096;

    private static final long DEFAULT_EXPIRATION_MINUTES = 60L;
    private static final long DEFAULT_RESET_EXPIRATION_MINUTES = 15L;

    private record SigningMaterial(SecretKey key, JwtParser parser) {
        static SigningMaterial from(SecretKey key) {
            return new SigningMaterial(
                    key, Jwts.parser().verifyWith(key).requireIssuer(ISSUER).requireAudience(AUDIENCE).build());
        }
    }

    private static final AtomicReference<SigningMaterial> SIGNING_MATERIAL =
            new AtomicReference<>(SigningMaterial.from(Jwts.SIG.HS256.key().build()));
    private static volatile long expirationMinutes = DEFAULT_EXPIRATION_MINUTES;
    private static volatile long resetPasswordExpiry = DEFAULT_RESET_EXPIRATION_MINUTES;

    /**
     * Configures the active HMAC signing key and token lifetimes at application startup.
     *
     * @param secretKey signing key (>= 256 bits)
     * @param accessTtlMinutes access token lifetime in minutes
     * @param resetTtlMinutes password-reset token lifetime in minutes
     */
    public static void configure(SecretKey secretKey, long accessTtlMinutes, long resetTtlMinutes) {
        Objects.requireNonNull(secretKey, "Signing key must not be null");
        if (accessTtlMinutes < 1 || resetTtlMinutes < 1) {
            throw new IllegalArgumentException("JWT TTL minutes must be positive");
        }
        SIGNING_MATERIAL.set(SigningMaterial.from(secretKey));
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
        Instant now = Instant.now();
        return Jwts.builder()
                .claims(claims != null ? claims : Map.of())
                .claim(TOKEN_TYPE_CLAIM, tokenType.getValue())
                .id(jti)
                .issuer(ISSUER)
                .audience()
                .add(AUDIENCE)
                .and()
                .subject(userName)
                .issuedAt(Date.from(now))
                .notBefore(Date.from(now))
                .expiration(Date.from(now.plus(ttlMinutes, ChronoUnit.MINUTES)))
                .signWith(SIGNING_MATERIAL.get().key())
                .compact();
    }

    public String extractUsername(String token) {
        return getTokenBody(token).getSubject();
    }

    public boolean validateToken(String token, UserDetails userDetails) {
        Claims claims = getTokenBody(token);
        return validateToken(claims, userDetails);
    }

    /** Validates already-parsed JWT claims against the loaded {@link UserDetails}. */
    public boolean validateToken(Claims claims, UserDetails userDetails) {
        if (claims == null || userDetails == null) {
            return false;
        }
        String username = claims.getSubject();
        Date expiration = claims.getExpiration();
        Date notBefore = claims.getNotBefore();
        Date now = new Date();
        if (username == null
                || !username.equals(userDetails.getUsername())
                || expiration == null
                || !expiration.after(now)
                || (notBefore != null && notBefore.after(now))
                || !userDetails.isEnabled()) {
            return false;
        }
        if (TokenType.ACCESS.getValue().equals(claims.get(TOKEN_TYPE_CLAIM, String.class))
                && userDetails instanceof VersionedUserDetails versioned) {
            Number tokenVersion = claims.get(TOKEN_VERSION_CLAIM, Number.class);
            return tokenVersion != null && tokenVersion.longValue() == versioned.tokenVersion();
        }
        return true;
    }

    public Claims getTokenBody(String token) {
        if (token == null || token.isBlank() || token.length() > MAX_TOKEN_LENGTH || !isCompactJws(token)) {
            throw new AppException(ErrorType.INVALID_TOKEN);
        }
        try {
            return SIGNING_MATERIAL.get().parser().parseSignedClaims(token).getPayload();
        } catch (ExpiredJwtException e) {
            throw new AppException(ErrorType.SESSION_EXPIRED);
        } catch (JwtException | IllegalArgumentException e) {
            throw new AppException(ErrorType.INVALID_TOKEN);
        }
    }

    /** Rejects non-3-segment tokens (e.g. 5-segment JWEs) before JJWT parsing to neutralize CVE-2026-142242. */
    private static boolean isCompactJws(String token) {
        int dots = 0;
        for (int i = 0; i < token.length(); i++) {
            if (token.charAt(i) == '.') {
                dots++;
                if (dots > 2) {
                    return false;
                }
            }
        }
        return dots == 2;
    }
}

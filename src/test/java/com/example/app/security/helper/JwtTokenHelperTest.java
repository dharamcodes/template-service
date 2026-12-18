package com.example.app.security.helper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.app.exception.AppException;
import com.example.app.exception.constant.ErrorType;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Map;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;

class JwtTokenHelperTest {

    private static final SecretKey TEST_KEY =
            new SecretKeySpec(
                    "TestJwtSecretKeyWithEnoughLength32Bytes!".getBytes(StandardCharsets.UTF_8), "HmacSHA256");

    @BeforeEach
    void setUp() {
        JwtTokenHelper.configure(TEST_KEY, 60L, 15L);
    }

    @Test
    @DisplayName("Should reject null key or non-positive TTLs in configure")
    void shouldValidateConfigurationParameters() {
        assertThatThrownBy(() -> JwtTokenHelper.configure(null, 60L, 15L)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> JwtTokenHelper.configure(TEST_KEY, 0L, 15L))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> JwtTokenHelper.configure(TEST_KEY, 60L, 0L))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName(
            "Should generate valid access and reset tokens with dynamic expiration and validate against active UserDetails")
    void shouldGenerateAndValidateTokens() {
        String token = JwtTokenHelper.generateToken("alice", Map.of("role", "APP_USER"));
        String resetToken = JwtTokenHelper.generateResetPasswordToken("alice", (String) null);

        UserDetails activeUser = User.builder().username("alice").password("secret").roles("APP_USER").build();
        UserDetails disabledUser =
                User.builder().username("alice").password("secret").disabled(true).roles("APP_USER").build();
        UserDetails otherUser = User.builder().username("bob").password("secret").roles("APP_USER").build();

        assertThat(JwtTokenHelper.extractUsername(token)).isEqualTo("alice");
        assertThat(JwtTokenHelper.validateToken(token, activeUser)).isTrue();
        assertThat(JwtTokenHelper.validateToken(resetToken, activeUser)).isTrue();
        assertThat(JwtTokenHelper.validateToken(token, disabledUser)).isFalse();
        assertThat(JwtTokenHelper.validateToken(token, otherUser)).isFalse();
        assertThat(JwtTokenHelper.validateToken((Claims) null, activeUser)).isFalse();
        assertThat(JwtTokenHelper.validateToken(JwtTokenHelper.getTokenBody(token), null)).isFalse();
    }

    @Test
    @DisplayName("Should throw INVALID_TOKEN for blank, malformed, or wrong-signature tokens")
    void shouldRejectInvalidTokens() {
        assertThatThrownBy(() -> JwtTokenHelper.getTokenBody(null))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INVALID_TOKEN);
        assertThatThrownBy(() -> JwtTokenHelper.getTokenBody("   "))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INVALID_TOKEN);
        assertThatThrownBy(() -> JwtTokenHelper.getTokenBody("not.a.jwt"))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INVALID_TOKEN);

        SecretKey wrongKey =
                new SecretKeySpec(
                        "AnotherCompletelyDifferent32ByteSecret!".getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        String foreignToken =
                Jwts.builder()
                        .issuer(JwtTokenHelper.ISSUER)
                        .audience()
                        .add(JwtTokenHelper.AUDIENCE)
                        .and()
                        .subject("alice")
                        .signWith(wrongKey)
                        .compact();
        assertThatThrownBy(() -> JwtTokenHelper.getTokenBody(foreignToken))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INVALID_TOKEN);

        // Wrong issuer / audience rejected
        String wrongIssuer =
                Jwts.builder()
                        .issuer("other-issuer")
                        .audience()
                        .add(JwtTokenHelper.AUDIENCE)
                        .and()
                        .subject("alice")
                        .signWith(TEST_KEY)
                        .compact();
        assertThatThrownBy(() -> JwtTokenHelper.getTokenBody(wrongIssuer))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INVALID_TOKEN);

        // 5-segment JWE token and oversized token rejected before JJWT parsing
        assertThatThrownBy(() -> JwtTokenHelper.getTokenBody("a.b.c.d.e"))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INVALID_TOKEN);
        assertThatThrownBy(() -> JwtTokenHelper.getTokenBody("a.".repeat(2100) + "c"))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INVALID_TOKEN);
    }

    @Test
    @DisplayName("Should throw SESSION_EXPIRED for expired tokens")
    void shouldRejectExpiredTokens() {
        String expired =
                Jwts.builder()
                        .issuer(JwtTokenHelper.ISSUER)
                        .audience()
                        .add(JwtTokenHelper.AUDIENCE)
                        .and()
                        .subject("alice")
                        .expiration(new Date(System.currentTimeMillis() - 60_000L))
                        .signWith(TEST_KEY)
                        .compact();

        assertThatThrownBy(() -> JwtTokenHelper.getTokenBody(expired))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.SESSION_EXPIRED);
    }

    @Test
    @DisplayName("Should handle null claims map and invalid Claims edge cases in validateToken")
    void shouldHandleNullClaimsAndInvalidClaimsValidation() {
        UserDetails activeUser = User.builder().username("alice").password("secret").roles("APP_USER").build();

        String tokenWithNullClaims = JwtTokenHelper.generateToken("alice", null);
        assertThat(JwtTokenHelper.validateToken(tokenWithNullClaims, activeUser)).isTrue();

        Claims noSubject = Jwts.claims().expiration(new Date(System.currentTimeMillis() + 60_000L)).build();
        assertThat(JwtTokenHelper.validateToken(noSubject, activeUser)).isFalse();

        Claims noExpiration = Jwts.claims().subject("alice").build();
        assertThat(JwtTokenHelper.validateToken(noExpiration, activeUser)).isFalse();

        Claims expiredClaims =
                Jwts.claims().subject("alice").expiration(new Date(System.currentTimeMillis() - 60_000L)).build();
        assertThat(JwtTokenHelper.validateToken(expiredClaims, activeUser)).isFalse();
    }
}

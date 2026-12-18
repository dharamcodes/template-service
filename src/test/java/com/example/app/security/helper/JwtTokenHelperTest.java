package com.example.app.security.helper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.app.exception.AppException;
import com.example.app.exception.constant.ErrorType;
import com.example.app.security.constant.RoleType;
import com.example.app.security.constant.TokenType;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;

class JwtTokenHelperTest {

    private static final SecretKey TEST_KEY =
            new SecretKeySpec(
                    "TestJwtSecretKeyWithEnoughLength32Bytes!".getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    private static final String DEFAULT_HEADER = "{\"alg\":\"HS256\",\"typ\":\"JWT\"}";
    private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();

    @BeforeEach
    void setUp() {
        JwtTokenHelper.configure(TEST_KEY, 60L, 15L);
    }

    @Test
    @DisplayName("Should reject null key, weak key (< 256 bits), or non-positive TTLs in configure")
    void shouldValidateConfigurationParameters() {
        SecretKey shortKey = new SecretKeySpec("too-short".getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        assertThatThrownBy(() -> JwtTokenHelper.configure(null, 60L, 15L)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> JwtTokenHelper.configure(shortKey, 60L, 15L))
                .isInstanceOf(IllegalArgumentException.class);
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
        String accessToken = JwtTokenHelper.generateAccessToken("alice", RoleType.APP_ADMIN, 3L);
        String defaultRoleAccessToken = JwtTokenHelper.generateAccessToken("alice", null, 1L);
        String resetToken = JwtTokenHelper.generateResetPasswordToken("alice", (String) null);

        UserDetails activeUser = User.builder().username("alice").password("secret").roles("APP_USER").build();
        UserDetails disabledUser =
                User.builder().username("alice").password("secret").disabled(true).roles("APP_USER").build();
        UserDetails otherUser = User.builder().username("bob").password("secret").roles("APP_USER").build();

        assertThat(JwtTokenHelper.extractUsername(token)).isEqualTo("alice");
        assertThat(JwtTokenHelper.getResetPasswordExpiryMinutes()).isEqualTo(15L);
        assertThat(JwtTokenHelper.validateToken(token, activeUser)).isTrue();
        assertThat(JwtTokenHelper.validateToken(accessToken, activeUser)).isTrue();
        assertThat(JwtTokenHelper.getTokenBody(accessToken).role()).isEqualTo(RoleType.APP_ADMIN.getValue());
        assertThat(JwtTokenHelper.getTokenBody(defaultRoleAccessToken).role()).isEqualTo(RoleType.APP_USER.getValue());
        assertThat(JwtTokenHelper.validateToken(resetToken, activeUser)).isTrue();
        assertThat(JwtTokenHelper.validateToken(token, disabledUser)).isFalse();
        assertThat(JwtTokenHelper.validateToken(token, otherUser)).isFalse();
        assertThat(JwtTokenHelper.validateToken((JwtClaims) null, activeUser)).isFalse();
        assertThat(JwtTokenHelper.validateToken(JwtTokenHelper.getTokenBody(token), null)).isFalse();

        // Array audience per RFC 7519 is accepted when it contains required audience
        long futureExp = Instant.now().getEpochSecond() + 300;
        String arrayAudToken =
                signRawJwt(
                        DEFAULT_HEADER,
                        "{\"iss\":\""
                                + JwtTokenHelper.ISSUER
                                + "\",\"aud\":[\"other\",\""
                                + JwtTokenHelper.AUDIENCE
                                + "\"],\"sub\":\"alice\",\"exp\":"
                                + futureExp
                                + "}",
                        TEST_KEY);
        assertThat(JwtTokenHelper.extractUsername(arrayAudToken)).isEqualTo("alice");
    }

    @Test
    @DisplayName(
            "Should throw INVALID_TOKEN for blank, malformed, wrong-signature, compressed, alg-confused, or claim-tampered tokens")
    void shouldRejectInvalidAndHardenedAttackTokens() {
        long futureExp = Instant.now().getEpochSecond() + 300;
        String validPayload =
                "{\"iss\":\""
                        + JwtTokenHelper.ISSUER
                        + "\",\"aud\":\""
                        + JwtTokenHelper.AUDIENCE
                        + "\",\"sub\":\"alice\",\"exp\":"
                        + futureExp
                        + "}";

        assertInvalidToken(null);
        assertInvalidToken("   ");
        assertInvalidToken("not.a.jwt");
        assertInvalidToken("only-two.segments");
        assertInvalidToken(".empty.header");
        assertInvalidToken("empty..payload");
        assertInvalidToken("empty.sig.");
        assertInvalidToken("a.b.c.d.e");
        assertInvalidToken("a.".repeat(2100) + "c");
        assertInvalidToken("abc=.def.ghi");

        // Wrong signing key
        SecretKey wrongKey =
                new SecretKeySpec(
                        "AnotherCompletelyDifferent32ByteSecret!".getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        assertInvalidToken(signRawJwt(DEFAULT_HEADER, validPayload, wrongKey));

        // Algorithm confusion (alg: none / RS256 / missing alg / bad typ)
        assertInvalidToken(signRawJwt("{\"alg\":\"none\",\"typ\":\"JWT\"}", validPayload, TEST_KEY));
        assertInvalidToken(signRawJwt("{\"alg\":\"RS256\",\"typ\":\"JWT\"}", validPayload, TEST_KEY));
        assertInvalidToken(signRawJwt("{\"typ\":\"JWT\"}", validPayload, TEST_KEY));
        assertInvalidToken(signRawJwt("{\"alg\":\"HS256\",\"typ\":\"JWE\"}", validPayload, TEST_KEY));

        // Explicit rejection of zip/enc/crit headers (CVE-2026-142242 defense-in-depth)
        assertInvalidToken(signRawJwt("{\"alg\":\"HS256\",\"zip\":\"DEF\"}", validPayload, TEST_KEY));
        assertInvalidToken(signRawJwt("{\"alg\":\"HS256\",\"zip\":\"GZIP\"}", validPayload, TEST_KEY));
        assertInvalidToken(signRawJwt("{\"alg\":\"HS256\",\"enc\":\"A256GCM\"}", validPayload, TEST_KEY));
        assertInvalidToken(signRawJwt("{\"alg\":\"HS256\",\"crit\":[\"exp\"]}", validPayload, TEST_KEY));

        // Non-object / malformed JSON / duplicate keys signed with valid key
        assertInvalidToken(signRawJwt("[]", validPayload, TEST_KEY));
        assertInvalidToken(signRawJwt("{invalid", validPayload, TEST_KEY));
        assertInvalidToken(
                signRawJwt(
                        DEFAULT_HEADER,
                        "{\"iss\":\""
                                + JwtTokenHelper.ISSUER
                                + "\",\"aud\":\""
                                + JwtTokenHelper.AUDIENCE
                                + "\",\"sub\":\"alice\",\"sub\":\"admin\",\"exp\":"
                                + futureExp
                                + "}",
                        TEST_KEY));

        // Wrong issuer, missing/wrong audience, missing exp, future nbf, wrong claim types
        assertInvalidToken(
                signRawJwt(
                        DEFAULT_HEADER,
                        "{\"iss\":\"other-issuer\",\"aud\":\""
                                + JwtTokenHelper.AUDIENCE
                                + "\",\"sub\":\"alice\",\"exp\":"
                                + futureExp
                                + "}",
                        TEST_KEY));
        assertInvalidToken(
                signRawJwt(
                        DEFAULT_HEADER,
                        "{\"iss\":\"" + JwtTokenHelper.ISSUER + "\",\"sub\":\"alice\",\"exp\":" + futureExp + "}",
                        TEST_KEY));
        assertInvalidToken(
                signRawJwt(
                        DEFAULT_HEADER,
                        "{\"iss\":\""
                                + JwtTokenHelper.ISSUER
                                + "\",\"aud\":[\"other\"],\"sub\":\"alice\",\"exp\":"
                                + futureExp
                                + "}",
                        TEST_KEY));
        assertInvalidToken(
                signRawJwt(
                        DEFAULT_HEADER,
                        "{\"iss\":\""
                                + JwtTokenHelper.ISSUER
                                + "\",\"aud\":123,\"sub\":\"alice\",\"exp\":"
                                + futureExp
                                + "}",
                        TEST_KEY));
        assertInvalidToken(
                signRawJwt(
                        DEFAULT_HEADER,
                        "{\"iss\":\""
                                + JwtTokenHelper.ISSUER
                                + "\",\"aud\":\""
                                + JwtTokenHelper.AUDIENCE
                                + "\",\"sub\":\"alice\"}",
                        TEST_KEY));
        assertInvalidToken(
                signRawJwt(
                        DEFAULT_HEADER,
                        "{\"iss\":\""
                                + JwtTokenHelper.ISSUER
                                + "\",\"aud\":\""
                                + JwtTokenHelper.AUDIENCE
                                + "\",\"sub\":\"alice\",\"nbf\":"
                                + (futureExp + 300)
                                + ",\"exp\":"
                                + (futureExp + 600)
                                + "}",
                        TEST_KEY));
        assertInvalidToken(
                signRawJwt(
                        DEFAULT_HEADER,
                        "{\"iss\":\""
                                + JwtTokenHelper.ISSUER
                                + "\",\"aud\":\""
                                + JwtTokenHelper.AUDIENCE
                                + "\",\"sub\":12345,\"exp\":"
                                + futureExp
                                + "}",
                        TEST_KEY));
        assertInvalidToken(
                signRawJwt(
                        DEFAULT_HEADER,
                        "{\"iss\":\""
                                + JwtTokenHelper.ISSUER
                                + "\",\"aud\":\""
                                + JwtTokenHelper.AUDIENCE
                                + "\",\"sub\":\"alice\",\"exp\":\"not-a-number\"}",
                        TEST_KEY));
    }

    @Test
    @DisplayName("Should throw SESSION_EXPIRED for expired tokens")
    void shouldRejectExpiredTokens() {
        long pastExp = Instant.now().getEpochSecond() - 60;
        String expired =
                signRawJwt(
                        DEFAULT_HEADER,
                        "{\"iss\":\""
                                + JwtTokenHelper.ISSUER
                                + "\",\"aud\":\""
                                + JwtTokenHelper.AUDIENCE
                                + "\",\"sub\":\"alice\",\"exp\":"
                                + pastExp
                                + "}",
                        TEST_KEY);

        assertThatThrownBy(() -> JwtTokenHelper.getTokenBody(expired))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.SESSION_EXPIRED);
    }

    @Test
    @DisplayName("Should handle null claims map and invalid JwtClaims edge cases in validateToken")
    void shouldHandleNullClaimsAndInvalidClaimsValidation() {
        UserDetails activeUser = User.builder().username("alice").password("secret").roles("APP_USER").build();
        VersionedUserDetails versionedUser = new TestVersionedUser("alice", 2L, true);

        String tokenWithNullClaims = JwtTokenHelper.generateToken("alice", null);
        assertThat(JwtTokenHelper.validateToken(tokenWithNullClaims, activeUser)).isTrue();

        Instant future = Instant.now().plusSeconds(60);
        Instant past = Instant.now().minusSeconds(60);

        JwtClaims noSubject =
                new JwtClaims(
                        "id", JwtTokenHelper.ISSUER, null, past, past, future, TokenType.ACCESS.getValue(), 0L, null);
        assertThat(JwtTokenHelper.validateToken(noSubject, activeUser)).isFalse();

        JwtClaims noExpiration =
                new JwtClaims(
                        "id", JwtTokenHelper.ISSUER, "alice", past, past, null, TokenType.ACCESS.getValue(), 0L, null);
        assertThat(JwtTokenHelper.validateToken(noExpiration, activeUser)).isFalse();

        JwtClaims expiredClaims =
                new JwtClaims(
                        "id", JwtTokenHelper.ISSUER, "alice", past, past, past, TokenType.ACCESS.getValue(), 0L, null);
        assertThat(JwtTokenHelper.validateToken(expiredClaims, activeUser)).isFalse();

        JwtClaims prematureClaims =
                new JwtClaims(
                        "id",
                        JwtTokenHelper.ISSUER,
                        "alice",
                        past,
                        future,
                        future.plusSeconds(60),
                        TokenType.ACCESS.getValue(),
                        0L,
                        null);
        assertThat(JwtTokenHelper.validateToken(prematureClaims, activeUser)).isFalse();

        JwtClaims matchingVersion =
                new JwtClaims(
                        "id",
                        JwtTokenHelper.ISSUER,
                        "alice",
                        past,
                        past,
                        future,
                        TokenType.ACCESS.getValue(),
                        2L,
                        null);
        assertThat(JwtTokenHelper.validateToken(matchingVersion, versionedUser)).isTrue();

        JwtClaims nullVersion =
                new JwtClaims(
                        "id",
                        JwtTokenHelper.ISSUER,
                        "alice",
                        past,
                        past,
                        future,
                        TokenType.ACCESS.getValue(),
                        null,
                        null);
        assertThat(JwtTokenHelper.validateToken(nullVersion, versionedUser)).isFalse();
    }

    private static void assertInvalidToken(String token) {
        assertThatThrownBy(() -> JwtTokenHelper.getTokenBody(token))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INVALID_TOKEN);
    }

    private static String signRawJwt(String headerJson, String payloadJson, SecretKey key) {
        try {
            String headerB64 = URL_ENCODER.encodeToString(headerJson.getBytes(StandardCharsets.UTF_8));
            String payloadB64 = URL_ENCODER.encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
            String signingInput = headerB64 + "." + payloadB64;
            Mac mac = Mac.getInstance(JwtTokenHelper.HMAC_ALGORITHM);
            mac.init(key);
            byte[] sig = mac.doFinal(signingInput.getBytes(StandardCharsets.US_ASCII));
            return signingInput + "." + URL_ENCODER.encodeToString(sig);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private record TestVersionedUser(String username, long tokenVersion, boolean enabled)
            implements VersionedUserDetails {
        @Override
        public Collection<? extends GrantedAuthority> getAuthorities() {
            return List.of(new SimpleGrantedAuthority("ROLE_APP_USER"));
        }

        @Override
        public String getPassword() {
            return "hash";
        }

        @Override
        public String getUsername() {
            return username;
        }

        @Override
        public boolean isEnabled() {
            return enabled;
        }
    }
}

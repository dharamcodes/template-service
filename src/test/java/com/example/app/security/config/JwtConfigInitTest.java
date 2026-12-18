package com.example.app.security.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.app.exception.ServerException;
import com.example.app.exception.constant.ErrorType;
import com.example.app.security.helper.JwtTokenHelper;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class JwtConfigInitTest {

    private static final String VALID_BASE64_KEY =
            Base64.getEncoder()
                    .encodeToString("0123456789ABCDEF0123456789ABCDEF0123456789AB".getBytes(StandardCharsets.UTF_8));

    @Test
    @DisplayName("Should fail closed with ServerException in prod/default profile when secret is blank or placeholder")
    void shouldFailClosedOutsideDevAndTest() {
        MockEnvironment prodEnv = new MockEnvironment().withProperty("spring.profiles.active", "prod");
        prodEnv.setActiveProfiles("prod");

        JwtProperties blankProps = new JwtProperties("   ", 60L, 15L);
        assertThatThrownBy(() -> new JwtConfigInit(blankProps, prodEnv).initialize())
                .isInstanceOf(ServerException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INTERNAL_ERROR)
                .hasMessageContaining("JWT_SECRET");

        JwtProperties placeholderProps =
                new JwtProperties("defaultTemplateDevJwtSecretForDeployAndLocal1234567890", 60L, 15L);
        assertThatThrownBy(() -> new JwtConfigInit(placeholderProps, prodEnv).initialize())
                .isInstanceOf(ServerException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INTERNAL_ERROR)
                .hasMessageContaining("placeholder");

        // Unset profile (empty active profiles) also fails closed
        MockEnvironment defaultEnv = new MockEnvironment();
        assertThatThrownBy(() -> new JwtConfigInit(blankProps, defaultEnv).initialize())
                .isInstanceOf(ServerException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INTERNAL_ERROR);
    }

    @Test
    @DisplayName("Should reject Base64 secrets shorter than 256 bits with ServerException in any profile")
    void shouldRejectShortBase64Secret() {
        MockEnvironment devEnv = new MockEnvironment();
        devEnv.setActiveProfiles("dev");

        JwtProperties shortProps =
                new JwtProperties(
                        Base64.getEncoder().encodeToString("too-short-key".getBytes(StandardCharsets.UTF_8)), 60L, 15L);

        assertThatThrownBy(() -> new JwtConfigInit(shortProps, devEnv).initialize())
                .isInstanceOf(ServerException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INTERNAL_ERROR)
                .hasMessageContaining("256 bits");

        JwtProperties invalidBase64Props = new JwtProperties("not valid base64 !!!", 60L, 15L);
        assertThatThrownBy(() -> new JwtConfigInit(invalidBase64Props, devEnv).initialize())
                .isInstanceOf(ServerException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INTERNAL_ERROR)
                .hasMessageContaining("Base64");
    }

    @Test
    @DisplayName("Should initialize signing key from valid Base64 secret in prod and ephemeral key in dev/test")
    void shouldInitializeValidSecretAndDevFallback() {
        MockEnvironment prodEnv = new MockEnvironment();
        prodEnv.setActiveProfiles("prod");
        JwtProperties validProps = new JwtProperties(VALID_BASE64_KEY, 30L, 10L);

        assertThatCode(() -> new JwtConfigInit(validProps, prodEnv).initialize()).doesNotThrowAnyException();
        assertThat(JwtTokenHelper.generateToken("alice", Map.of())).isNotBlank();
        assertThat(validProps.toString()).doesNotContain(VALID_BASE64_KEY);

        MockEnvironment testEnv = new MockEnvironment();
        testEnv.setActiveProfiles("test");
        JwtProperties emptyProps = new JwtProperties(null, 60L, 15L);
        assertThatCode(() -> new JwtConfigInit(emptyProps, testEnv).initialize()).doesNotThrowAnyException();
    }
}

package com.example.app.security.helper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.app.exception.AppException;
import com.example.app.exception.constant.ErrorType;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

class IdentityContextUtilsTest {

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Should fail closed when security context is missing, unauthenticated, or anonymous")
    void shouldFailClosedWhenUnauthenticated() {
        SecurityContextHolder.clearContext();
        assertThatThrownBy(IdentityContextUtils::requireAuthenticatedUsername)
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INVALID_CREDENTIALS);

        var unauthenticated = new UsernamePasswordAuthenticationToken("alice", null);
        unauthenticated.setAuthenticated(false);
        SecurityContextHolder.getContext().setAuthentication(unauthenticated);
        assertThatThrownBy(IdentityContextUtils::requireAuthenticatedUsername)
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INVALID_CREDENTIALS);

        SecurityContextHolder.getContext()
                .setAuthentication(
                        new UsernamePasswordAuthenticationToken(
                                "anonymousUser", null, List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS"))));
        assertThatThrownBy(IdentityContextUtils::requireAuthenticatedUsername)
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INVALID_CREDENTIALS);
    }

    @Test
    @DisplayName("Should enforce self-or-admin checks and sanitize log inputs")
    void shouldEnforceSelfOrAdminAndSanitizeLogs() {
        SecurityContextHolder.getContext()
                .setAuthentication(
                        new UsernamePasswordAuthenticationToken(
                                "alice", null, List.of(new SimpleGrantedAuthority("ROLE_APP_USER"))));

        assertThat(IdentityContextUtils.requireAuthenticatedUsername()).isEqualTo("alice");
        assertThat(IdentityContextUtils.isAdminOrSuperUser()).isFalse();
        IdentityContextUtils.requireSelfOrAdmin("alice");
        assertThatThrownBy(() -> IdentityContextUtils.requireSelfOrAdmin("bob"))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.ACCESS_DENIED);

        SecurityContextHolder.getContext()
                .setAuthentication(
                        new UsernamePasswordAuthenticationToken(
                                "root", null, List.of(new SimpleGrantedAuthority("ROLE_SUPER_USER"))));
        assertThat(IdentityContextUtils.isAdminOrSuperUser()).isTrue();
        IdentityContextUtils.requireSelfOrAdmin("bob");

        assertThat(IdentityContextUtils.sanitizeForLog(null)).isNull();
        assertThat(IdentityContextUtils.sanitizeForLog("bad\r\n\tinput")).isEqualTo("bad___input");
        assertThat(IdentityContextUtils.sanitizeForLog("ansi\u001b[31mred\u2028line"))
                .doesNotContain("\u001b")
                .doesNotContain("\u2028");
        assertThat(IdentityContextUtils.sanitizeForLog("a".repeat(200))).hasSize(131).endsWith("...");

        assertThat(IdentityContextUtils.isSuperUser()).isTrue();
        assertThat(IdentityContextUtils.getHighestRole())
                .contains(com.example.app.security.constant.RoleType.SUPER_USER);
        assertThat(IdentityContextUtils.isPasswordResetAuthentication()).isFalse();
        assertThat(IdentityContextUtils.getResetTokenId()).isEmpty();

        SecurityContextHolder.getContext()
                .setAuthentication(
                        new UsernamePasswordAuthenticationToken(
                                "alice", "jti-abc", List.of(new SimpleGrantedAuthority("ROLE_PASSWORD_RESET"))));
        assertThat(IdentityContextUtils.isPasswordResetAuthentication()).isTrue();
        assertThat(IdentityContextUtils.getResetTokenId()).contains("jti-abc");
    }

    @Test
    @DisplayName("Should exercise IdentityEmailHelper methods cleanly")
    void shouldExerciseEmailHelper() {
        assertThat(IdentityEmailHelper.sendPasswordResetEmail("user@example.com", "token")).isTrue();
        IdentityEmailHelper.sendEmail("user@example.com", "subject", "body");
    }

    @Test
    @DisplayName("Should fail closed for null/blank authentication names and empty/null authorities")
    void shouldHandleNullBlankNamesAndEmptyAuthorities() {
        SecurityContextHolder.clearContext();
        assertThat(IdentityContextUtils.isAdminOrSuperUser()).isFalse();

        SecurityContextHolder.getContext()
                .setAuthentication(new UsernamePasswordAuthenticationToken("alice", null, List.of()));
        assertThat(IdentityContextUtils.isAdminOrSuperUser()).isFalse();

        var blankNameAuth =
                new UsernamePasswordAuthenticationToken(
                        "   ", null, List.of(new SimpleGrantedAuthority("ROLE_APP_USER")));
        SecurityContextHolder.getContext().setAuthentication(blankNameAuth);
        assertThatThrownBy(IdentityContextUtils::requireAuthenticatedUsername)
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INVALID_CREDENTIALS);

        org.springframework.security.core.Authentication nullNameAuth =
                org.mockito.Mockito.mock(org.springframework.security.core.Authentication.class);
        org.mockito.Mockito.when(nullNameAuth.isAuthenticated()).thenReturn(true);
        org.mockito.Mockito.when(nullNameAuth.getPrincipal()).thenReturn("principal");
        org.mockito.Mockito.when(nullNameAuth.getName()).thenReturn(null);
        SecurityContextHolder.getContext().setAuthentication(nullNameAuth);
        assertThatThrownBy(IdentityContextUtils::requireAuthenticatedUsername)
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INVALID_CREDENTIALS);
    }
}

package com.example.app.security.helper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.app.exception.AppException;
import com.example.app.exception.ServerException;
import com.example.app.exception.ServiceException;
import com.example.app.exception.constant.ErrorType;
import com.example.app.security.constant.RoleType;
import com.example.app.security.model.entity.IdentityEntity;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class SecurityPolicyHelpersTest {

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("ServiceException sealed hierarchy supports detail messages and causes cleanly")
    void shouldConstructSealedDomainExceptions() {
        RuntimeException cause = new RuntimeException("root cause");

        ServiceException appDetail = new AppException(ErrorType.INVALID_PARAMETER, "bad field");
        ServiceException appCause = new AppException(ErrorType.DATA_EXISTS, "conflict", cause);
        ServiceException serverDetail = new ServerException(ErrorType.INTERNAL_ERROR, "boot misconfig");
        ServiceException serverCause = new ServerException(ErrorType.INTERNAL_ERROR, "sha256 failure", cause);

        assertThat(appDetail.getErrorType()).isEqualTo(ErrorType.INVALID_PARAMETER);
        assertThat(appDetail.getMessage()).isEqualTo("bad field");
        assertThat(appCause.getCause()).isSameAs(cause);
        assertThat(serverDetail.getErrorType()).isEqualTo(ErrorType.INTERNAL_ERROR);
        assertThat(serverDetail.getMessage()).isEqualTo("boot misconfig");
        assertThat(serverCause.getCause()).isSameAs(cause);
    }

    @Test
    @DisplayName("IdentityPolicyValidator normalizes, validates usernames/emails/passwords, and hashes SHA-256")
    void shouldValidateIdentityPoliciesAndHashTokens() {
        assertThat(IdentityPolicyValidator.normalizeUserName("  alice  ")).isEqualTo("alice");
        assertThat(IdentityPolicyValidator.normalizeUserName(null)).isNull();
        assertThat(IdentityPolicyValidator.requireValidNormalizedEmail("  Alice@Example.COM "))
                .isEqualTo("alice@example.com");

        assertThatCode(() -> IdentityPolicyValidator.validateUserName("alice_01", false)).doesNotThrowAnyException();
        assertThatCode(() -> IdentityPolicyValidator.validateUserName("admin", true)).doesNotThrowAnyException();
        assertThatThrownBy(() -> IdentityPolicyValidator.validateUserName("admin", false))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INVALID_PARAMETER);
        assertThatThrownBy(() -> IdentityPolicyValidator.validateUserName("system", true))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INVALID_PARAMETER);
        assertThatThrownBy(() -> IdentityPolicyValidator.requireValidNormalizedEmail("invalid-email"))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INVALID_EMAIL_FORMAT);

        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
        String encoded = encoder.encode("SecretPass123!");
        assertThatCode(() -> IdentityPolicyValidator.verifyCurrentPassword("SecretPass123!", encoded, encoder))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> IdentityPolicyValidator.verifyCurrentPassword("WrongPass123!", encoded, encoder))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.PASSWORD_MISMATCH);

        assertThat(IdentityPolicyValidator.sha256Hex("sample-jti")).hasSize(64);
    }

    @Test
    @DisplayName("RoleType.expandedRoles and RoleAuthorizationPolicy enforce strict vertical hierarchy")
    void shouldEnforceRoleHierarchyAndExpansion() {
        assertThat(RoleType.APP_USER.expandedRoles()).containsExactly(RoleType.APP_USER);
        assertThat(RoleType.SUPER_USER.expandedRoles())
                .containsExactly(RoleType.APP_USER, RoleType.APP_MANAGER, RoleType.APP_ADMIN, RoleType.SUPER_USER);

        SecurityContextHolder.getContext()
                .setAuthentication(
                        new UsernamePasswordAuthenticationToken(
                                "admin", null, List.of(new SimpleGrantedAuthority("ROLE_APP_ADMIN"))));

        assertThat(RoleAuthorizationPolicy.canAssignRole(RoleType.APP_MANAGER)).isTrue();
        assertThat(RoleAuthorizationPolicy.canAssignRole(RoleType.APP_ADMIN)).isFalse();
        assertThatCode(() -> RoleAuthorizationPolicy.requireCanManageTarget(RoleType.APP_USER))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> RoleAuthorizationPolicy.requireCanManageTarget(RoleType.SUPER_USER))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.ACCESS_DENIED);

        IdentityEntity superUser =
                IdentityEntity.builder().userName("rootUser").role(RoleType.SUPER_USER).isActive(true).build();
        assertThatThrownBy(() -> RoleAuthorizationPolicy.ensureNotLastActiveSuperUser(superUser, () -> 1L))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.OPERATION_NOT_ALLOWED);
        assertThatCode(() -> RoleAuthorizationPolicy.ensureNotLastActiveSuperUser(superUser, () -> 2L))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("SecurityErrorResponseWriter emits canonical AppErrorModel JSON and respects committed responses")
    void shouldWriteCanonicalErrorJsonAndSkipCommitted() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        SecurityErrorResponseWriter.write(
                response,
                HttpStatus.UNAUTHORIZED,
                ErrorType.INVALID_TOKEN,
                "Invalid token.",
                "WWW-Authenticate",
                "Bearer");

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader("WWW-Authenticate")).isEqualTo("Bearer");
        assertThat(response.getContentAsString()).contains("E0013").contains("Invalid token.");

        MockHttpServletResponse committed = new MockHttpServletResponse();
        committed.setCommitted(true);
        SecurityErrorResponseWriter.write(committed, HttpStatus.FORBIDDEN, ErrorType.ACCESS_DENIED, "Access denied.");
        assertThat(committed.getContentAsString()).isEmpty();
    }
}

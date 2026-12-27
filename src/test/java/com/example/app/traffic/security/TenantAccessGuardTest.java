package com.example.app.traffic.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.app.common.config.CacheConfig;
import com.example.app.exception.AppException;
import com.example.app.exception.constant.ErrorType;
import com.example.app.security.constant.RoleType;
import com.example.app.security.constant.TokenType;
import com.example.app.traffic.model.entity.TenantMembershipEntity;
import com.example.app.traffic.model.request.TenantMembershipRequest;
import com.example.app.traffic.repository.TenantMembershipRepository;
import com.example.app.traffic.service.TenantMembershipService;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.cache.CacheManager;
import org.springframework.cache.support.SimpleCacheManager;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

class TenantAccessGuardTest {

    private TenantMembershipRepository tenantMembershipRepository;
    private TenantMembershipService tenantMembershipService;
    private TenantAccessGuard tenantAccessGuard;

    @BeforeEach
    void setUp() {
        tenantMembershipRepository = mock(TenantMembershipRepository.class);
        CacheManager cacheManager = new CacheConfig().cacheManager();
        ((SimpleCacheManager) cacheManager).afterPropertiesSet();
        tenantMembershipService = new TenantMembershipService(tenantMembershipRepository, cacheManager);
        tenantAccessGuard = new TenantAccessGuard(tenantMembershipService);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void requireTenantAccess_Unauthenticated_ThrowsInvalidCredentials() {
        assertThatThrownBy(() -> tenantAccessGuard.requireTenantAccess("metro-nyc", RoleType.APP_USER))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.INVALID_CREDENTIALS);
    }

    @Test
    void requireTenantAccess_PasswordResetAuthentication_ThrowsAccessDenied() {
        authenticate("officer1", "ROLE_" + TokenType.PASSWORD_RESET.getValue(), "ROLE_APP_ADMIN");

        assertThatThrownBy(() -> tenantAccessGuard.requireTenantAccess("metro-nyc", RoleType.APP_USER))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.ACCESS_DENIED);
    }

    @Test
    void requireTenantAccess_NullOrBlankHeader_ThrowsMissingParameter() {
        authenticate("su_admin", "ROLE_SUPER_USER");

        assertThatThrownBy(() -> tenantAccessGuard.requireTenantAccess(null, RoleType.APP_USER))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.MISSING_PARAMETER);

        assertThatThrownBy(() -> tenantAccessGuard.requireTenantAccess("   ", RoleType.APP_USER))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.MISSING_PARAMETER);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "a",
                "_metro",
                "-metro",
                "metro/nyc",
                "metro.nyc",
                "metro nyc",
                "a012345678901234567890123456789012345678901234567890123456789012"
            })
    void requireTenantAccess_InvalidHeaderRegexBounds_ThrowsInvalidParameter(String invalidHeader) {
        authenticate("su_admin", "ROLE_SUPER_USER");

        assertThatThrownBy(() -> tenantAccessGuard.requireTenantAccess(invalidHeader, RoleType.APP_USER))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.INVALID_PARAMETER);
    }

    @Test
    void requireTenantAccess_ValidMinAndMaxHeaderBoundsAndUppercase_NormalizesCleanly() {
        authenticate("su_admin", "ROLE_SUPER_USER");
        String max63 = "a" + "9".repeat(62);

        assertThat(tenantAccessGuard.requireTenantAccess("ab", RoleType.APP_ADMIN)).isEqualTo("ab");
        assertThat(tenantAccessGuard.requireTenantAccess("  Metro-NYC_01  ", RoleType.APP_ADMIN))
                .isEqualTo("metro-nyc_01");
        assertThat(tenantAccessGuard.requireTenantAccess(max63, RoleType.APP_ADMIN)).isEqualTo(max63);
        verifyNoInteractions(tenantMembershipRepository);
    }

    @Test
    void requireTenantAccess_MultiValueTenantHeader_ThrowsInvalidParameter() {
        authenticate("su_admin", "ROLE_SUPER_USER");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(TenantAccessGuard.TENANT_HEADER, "metro-nyc");
        request.addHeader(TenantAccessGuard.TENANT_HEADER, "metro-la");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        assertThatThrownBy(() -> tenantAccessGuard.requireTenantAccess("metro-nyc", RoleType.APP_USER))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.INVALID_PARAMETER);
    }

    @Test
    void requireTenantAccess_MissingRoleOrInsufficientRole_ThrowsAccessDenied() {
        authenticate("mystery_user", "ROLE_UNRECOGNIZED");
        assertThatThrownBy(() -> tenantAccessGuard.requireTenantAccess("metro-nyc", RoleType.APP_USER))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.ACCESS_DENIED);

        authenticate("basic_user", "ROLE_APP_USER");
        assertThatThrownBy(() -> tenantAccessGuard.requireTenantAccess("metro-nyc", RoleType.APP_MANAGER))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.ACCESS_DENIED);
    }

    @Test
    void requireTenantAccess_NonSuperUserMembershipCacheHitAndEvictionLifecycle() {
        authenticate("admin_nyc", "ROLE_APP_ADMIN");
        when(tenantMembershipRepository.findByTenantIdAndUsername("metro-nyc", "admin_nyc"))
                .thenReturn(Optional.empty());

        // Negative membership result is cached and fails closed
        assertThatThrownBy(() -> tenantAccessGuard.requireTenantAccess("metro-nyc", RoleType.APP_ADMIN))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.ACCESS_DENIED);
        assertThatThrownBy(() -> tenantAccessGuard.requireTenantAccess("metro-nyc", RoleType.APP_ADMIN))
                .isInstanceOf(AppException.class);
        verify(tenantMembershipRepository, times(1)).findByTenantIdAndUsername("metro-nyc", "admin_nyc");

        // Creating membership evicts negative cache entry immediately
        TenantMembershipEntity activeEntity =
                TenantMembershipEntity.builder().tenantId("metro-nyc").username("admin_nyc").active(true).build();
        when(tenantMembershipRepository.insert(any(TenantMembershipEntity.class))).thenReturn(activeEntity);
        when(tenantMembershipRepository.findByTenantIdAndUsername("metro-nyc", "admin_nyc"))
                .thenReturn(Optional.of(activeEntity));

        tenantMembershipService.createMembership("metro-nyc", new TenantMembershipRequest("  admin_nyc  "));
        assertThat(tenantAccessGuard.requireTenantAccess("metro-nyc", RoleType.APP_ADMIN)).isEqualTo("metro-nyc");
        assertThat(tenantAccessGuard.requireTenantAccess("metro-nyc", RoleType.APP_ADMIN)).isEqualTo("metro-nyc");
        verify(tenantMembershipRepository, times(2)).findByTenantIdAndUsername("metro-nyc", "admin_nyc");

        // Deactivating membership evicts positive cache entry immediately
        TenantMembershipEntity inactiveEntity =
                TenantMembershipEntity.builder().tenantId("metro-nyc").username("admin_nyc").active(false).build();
        when(tenantMembershipRepository.save(any(TenantMembershipEntity.class))).thenReturn(inactiveEntity);
        tenantMembershipService.deactivateMembership("metro-nyc", "admin_nyc");

        when(tenantMembershipRepository.findByTenantIdAndUsername("metro-nyc", "admin_nyc"))
                .thenReturn(Optional.of(inactiveEntity));
        assertThatThrownBy(() -> tenantAccessGuard.requireTenantAccess("metro-nyc", RoleType.APP_ADMIN))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.ACCESS_DENIED);
    }

    @Test
    void membershipService_UsernameNormalizationBounds_ThrowsInvalidParameter() {
        assertThatThrownBy(() -> tenantMembershipService.deactivateMembership("metro-nyc", null))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.INVALID_PARAMETER);

        assertThatThrownBy(() -> tenantMembershipService.deactivateMembership("metro-nyc", "  ab  "))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.INVALID_PARAMETER);

        assertThatThrownBy(() -> tenantMembershipService.deactivateMembership("metro-nyc", "u".repeat(65)))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.INVALID_PARAMETER);
    }

    private static void authenticate(String username, String... authorities) {
        List<SimpleGrantedAuthority> granted =
                java.util.Arrays.stream(authorities).map(SimpleGrantedAuthority::new).toList();
        SecurityContextHolder.getContext()
                .setAuthentication(new UsernamePasswordAuthenticationToken(username, "n/a", granted));
    }
}

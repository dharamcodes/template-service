package com.example.app.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.app.application.service.impl.IdentityServiceImpl;
import com.example.app.application.service.mapper.IdentityServiceMapper;
import com.example.app.common.mapper.MapperFactory;
import com.example.app.common.mapper.MapperType;
import com.example.app.exception.AppException;
import com.example.app.exception.constant.ErrorType;
import com.example.app.security.constant.RoleType;
import com.example.app.security.helper.JwtTokenHelper;
import com.example.app.security.model.entity.AccountEntity;
import com.example.app.security.model.entity.IdentityEntity;
import com.example.app.security.model.entity.PasswordResetTokenEntity;
import com.example.app.security.model.request.IdentityRequest;
import com.example.app.security.model.request.LoginRequest;
import com.example.app.security.model.request.PasswordRequest;
import com.example.app.security.model.request.UpdateIdentityRequest;
import com.example.app.security.model.response.IdentityResponse;
import com.example.app.security.repository.IdentityRepository;
import com.example.app.security.repository.PasswordResetTokenRepository;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

class IdentityServiceImplTest {

    private AuthenticationManager authenticationManager;
    private PasswordEncoder passwordEncoder;
    private IdentityRepository identityRepository;
    private PasswordResetTokenRepository passwordResetTokenRepository;
    private MongoTemplate mongoTemplate;
    private MapperFactory<IdentityServiceMapper> mapperFactory;
    private IdentityServiceMapper mapper;
    private IdentityServiceImpl service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        JwtTokenHelper.configure(
                new SecretKeySpec(
                        "TestJwtSecretKeyWithEnoughLength32Bytes!".getBytes(StandardCharsets.UTF_8), "HmacSHA256"),
                60L,
                15L);
        authenticationManager = mock(AuthenticationManager.class);
        passwordEncoder = mock(PasswordEncoder.class);
        identityRepository = mock(IdentityRepository.class);
        passwordResetTokenRepository = mock(PasswordResetTokenRepository.class);
        mongoTemplate = mock(MongoTemplate.class);
        mapperFactory = mock(MapperFactory.class);
        mapper = mock(IdentityServiceMapper.class);
        when(mapperFactory.getMapper(MapperType.AUTH_MAPPER)).thenReturn(mapper);
        service =
                new IdentityServiceImpl(
                        authenticationManager,
                        passwordEncoder,
                        identityRepository,
                        passwordResetTokenRepository,
                        mongoTemplate,
                        mapperFactory);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Should handle missing entity, disabled anti-enumeration, >72B password, and bootstrap super user")
    void shouldHandleLoginMissingEntityDisabledAndBootstrapSuperUser() {
        when(identityRepository.findByUserName("ghost")).thenReturn(null);
        assertThatThrownBy(() -> service.login(LoginRequest.builder().userName("ghost").password("pw123456").build()))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INVALID_CREDENTIALS);

        // Disabled user login returns generic INVALID_CREDENTIALS (E0009) and calls timing equalizer
        doThrow(new DisabledException("disabled")).when(authenticationManager).authenticate(any());
        assertThatThrownBy(() ->
                        service.login(LoginRequest.builder().userName("inactive").password("StrongPass123!").build()))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INVALID_CREDENTIALS);
        verify(passwordEncoder).matches(eq("StrongPass123!"), any());

        // >72-byte password rejected before authenticationManager
        assertThatThrownBy(() ->
                        service.login(LoginRequest.builder().userName("alice").password("a".repeat(73) + "1").build()))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INVALID_CREDENTIALS);

        IdentityRequest adminReq =
                IdentityRequest.builder()
                        .userName("superops")
                        .email("superops@example.com")
                        .password("StrongPass123!")
                        .role(RoleType.SUPER_USER)
                        .isActive(true)
                        .build();
        IdentityEntity entity =
                IdentityEntity.builder().userName("superops").role(RoleType.SUPER_USER).isActive(true).build();
        when(identityRepository.findByUserName("superops")).thenReturn(null);
        when(passwordEncoder.encode("StrongPass123!")).thenReturn("encoded");
        when(mapper.requestToEntity(adminReq)).thenReturn(entity);
        when(identityRepository.save(entity)).thenReturn(entity);
        when(mapper.entityToResponse(entity))
                .thenReturn(
                        IdentityResponse.builder()
                                .userName("superops")
                                .role(RoleType.SUPER_USER)
                                .isActive(true)
                                .build());

        IdentityResponse resp = service.bootstrapSuperUser(adminReq);
        assertThat(resp.role()).isEqualTo(RoleType.SUPER_USER);
    }

    @Test
    @DisplayName("Should reject blank, reserved, invalid-email, and weak/oversized passwords on signup")
    void shouldRejectInvalidSignupInputs() {
        assertThatThrownBy(() -> service.signup(IdentityRequest.builder().build()))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INVALID_PARAMETER);

        // Reserved username blocked on signup
        assertThatThrownBy(() ->
                        service.signup(
                                IdentityRequest.builder()
                                        .userName("system")
                                        .email("sys@example.com")
                                        .password("StrongPass123!")
                                        .role(RoleType.APP_USER)
                                        .build()))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INVALID_PARAMETER);

        // Password without digit rejected
        assertThatThrownBy(() ->
                        service.signup(
                                IdentityRequest.builder()
                                        .userName("alice01")
                                        .email("alice01@example.com")
                                        .password("OnlyLettersPassword")
                                        .role(RoleType.APP_USER)
                                        .build()))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INVALID_CREDENTIALS_FORMAT);

        // Password exceeding 72 UTF-8 bytes rejected
        assertThatThrownBy(() ->
                        service.signup(
                                IdentityRequest.builder()
                                        .userName("alice02")
                                        .email("alice02@example.com")
                                        .password("A1".repeat(40))
                                        .role(RoleType.APP_USER)
                                        .build()))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INVALID_CREDENTIALS_FORMAT);
    }

    @Test
    @DisplayName("Should enforce vertical RBAC hierarchy, last SUPER_USER guard, and cascade deactivation")
    void shouldEnforceVerticalRbacAndLastSuperUserGuard() {
        // APP_ADMIN cannot promote self to SUPER_USER or manage SUPER_USER / peer APP_ADMIN
        SecurityContextHolder.getContext()
                .setAuthentication(
                        new UsernamePasswordAuthenticationToken(
                                "adminOne",
                                null,
                                List.of(
                                        new SimpleGrantedAuthority("ROLE_APP_USER"),
                                        new SimpleGrantedAuthority("ROLE_APP_MANAGER"),
                                        new SimpleGrantedAuthority("ROLE_APP_ADMIN"))));

        IdentityEntity adminOne =
                IdentityEntity.builder().userName("adminOne").role(RoleType.APP_ADMIN).isActive(true).build();
        IdentityEntity superBoss =
                IdentityEntity.builder().userName("superBoss").role(RoleType.SUPER_USER).isActive(true).build();
        IdentityEntity peerAdmin =
                IdentityEntity.builder().userName("adminTwo").role(RoleType.APP_ADMIN).isActive(true).build();

        when(identityRepository.findByUserName("adminOne")).thenReturn(adminOne);
        when(identityRepository.findByUserName("superBoss")).thenReturn(superBoss);
        when(identityRepository.findByUserName("adminTwo")).thenReturn(peerAdmin);

        // APP_ADMIN cannot self-promote to SUPER_USER
        assertThatThrownBy(() ->
                        service.updateAuthenticationDetails(
                                "adminOne", UpdateIdentityRequest.builder().role(RoleType.SUPER_USER).build()))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.ACCESS_DENIED);

        // APP_ADMIN cannot modify SUPER_USER or peer APP_ADMIN
        assertThatThrownBy(() ->
                        service.updateAuthenticationDetails(
                                "superBoss", UpdateIdentityRequest.builder().isActive(false).build()))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.ACCESS_DENIED);
        assertThatThrownBy(() -> service.deactivateAuthentication("adminTwo"))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.ACCESS_DENIED);

        // APP_ADMIN cannot provision APP_ADMIN or SUPER_USER via signup
        assertThatThrownBy(() ->
                        service.signup(
                                IdentityRequest.builder()
                                        .userName("newAdmin")
                                        .email("newadmin@example.com")
                                        .password("StrongPass123!")
                                        .role(RoleType.APP_ADMIN)
                                        .build()))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.ACCESS_DENIED);

        // SUPER_USER cannot deactivate or demote the last active SUPER_USER
        SecurityContextHolder.getContext()
                .setAuthentication(
                        new UsernamePasswordAuthenticationToken(
                                "superBoss", null, List.of(new SimpleGrantedAuthority("ROLE_SUPER_USER"))));
        when(identityRepository.countByRoleAndIsActive(RoleType.SUPER_USER, true)).thenReturn(1L);

        assertThatThrownBy(() -> service.deactivateAuthentication("superBoss"))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.OPERATION_NOT_ALLOWED);
        assertThatThrownBy(() ->
                        service.updateAuthenticationDetails(
                                "superBoss", UpdateIdentityRequest.builder().role(RoleType.APP_ADMIN).build()))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.OPERATION_NOT_ALLOWED);

        // Deactivating an identity with accounts increments tokenVersion and cascades to AccountEntity
        IdentityEntity bob =
                IdentityEntity.builder()
                        .userName("bob")
                        .role(RoleType.APP_USER)
                        .isActive(true)
                        .tokenVersion(1L)
                        .identifiers(Set.of("A4U1234567890123456"))
                        .build();
        when(identityRepository.findByUserName("bob")).thenReturn(bob);
        service.deactivateAuthentication("bob");
        assertThat(bob.getIsActive()).isFalse();
        assertThat(bob.currentTokenVersion()).isEqualTo(2L);
        verify(mongoTemplate).updateMulti(any(Query.class), any(Update.class), eq(AccountEntity.class));
    }

    @Test
    @DisplayName("Should handle admin operations, currentPassword verification, and single-use reset tokens")
    void shouldHandleAdminCurrentPasswordAndSingleUseResetTokens() {
        SecurityContextHolder.getContext()
                .setAuthentication(
                        new UsernamePasswordAuthenticationToken(
                                "superadmin", null, List.of(new SimpleGrantedAuthority("ROLE_SUPER_USER"))));

        when(identityRepository.findByUserName("missing")).thenReturn(null);

        assertThatThrownBy(() -> service.getByUserName("missing"))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.DATA_NOT_FOUND);
        assertThatThrownBy(
                        () -> service.updateAuthenticationDetails("missing", UpdateIdentityRequest.builder().build()))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.USER_NOT_FOUND);
        assertThatThrownBy(() -> service.deactivateAuthentication("missing"))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.DATA_NOT_FOUND);
        assertThatThrownBy(() ->
                        service.changePassword(
                                PasswordRequest.builder()
                                        .userName("missing")
                                        .password("NewPassword123!")
                                        .confirmPassword("NewPassword123!")
                                        .build()))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.USER_NOT_FOUND);

        IdentityEntity existing =
                IdentityEntity.builder()
                        .userName("alice")
                        .email("alice@example.com")
                        .password("encoded-old")
                        .role(RoleType.APP_USER)
                        .isActive(true)
                        .tokenVersion(0L)
                        .build();
        when(identityRepository.findByUserName("alice")).thenReturn(existing);
        when(identityRepository.save(any())).thenReturn(existing);
        when(mapper.entityToResponse(any())).thenReturn(IdentityResponse.builder().userName("alice").build());

        service.updateAuthenticationDetails(
                "alice", UpdateIdentityRequest.builder().role(RoleType.APP_MANAGER).build());
        assertThat(existing.getRole()).isEqualTo(RoleType.APP_MANAGER);
        assertThat(existing.currentTokenVersion()).isEqualTo(1L);
        verify(identityRepository).save(existing);

        assertThatThrownBy(() ->
                        service.updateAuthenticationDetails(
                                "alice", UpdateIdentityRequest.builder().password("short").build()))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INVALID_CREDENTIALS_FORMAT);

        // Self-service password change requires valid currentPassword
        SecurityContextHolder.getContext()
                .setAuthentication(
                        new UsernamePasswordAuthenticationToken(
                                "alice", null, List.of(new SimpleGrantedAuthority("ROLE_APP_USER"))));
        when(passwordEncoder.matches("WrongPass123!", "encoded-old")).thenReturn(false);
        when(passwordEncoder.matches("CurrentPass123!", "encoded-old")).thenReturn(true);
        when(passwordEncoder.encode("NewPassword123!")).thenReturn("encoded-new");

        assertThatThrownBy(() ->
                        service.changePassword(
                                PasswordRequest.builder()
                                        .userName("alice")
                                        .currentPassword("WrongPass123!")
                                        .password("NewPassword123!")
                                        .confirmPassword("NewPassword123!")
                                        .build()))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.PASSWORD_MISMATCH);

        service.changePassword(
                PasswordRequest.builder()
                        .userName("alice")
                        .currentPassword("CurrentPass123!")
                        .password("NewPassword123!")
                        .confirmPassword("NewPassword123!")
                        .build());
        assertThat(existing.currentTokenVersion()).isEqualTo(2L);

        // Single-use reset flow: first consume succeeds, replay returns INVALID_TOKEN
        SecurityContextHolder.getContext()
                .setAuthentication(
                        new UsernamePasswordAuthenticationToken(
                                "alice", "jti-single-use", List.of(new SimpleGrantedAuthority("ROLE_PASSWORD_RESET"))));
        when(mongoTemplate.findAndModify(any(Query.class), any(Update.class), eq(PasswordResetTokenEntity.class)))
                .thenReturn(PasswordResetTokenEntity.builder().userName("alice").used(false).build())
                .thenReturn(null);

        service.changePassword(
                PasswordRequest.builder()
                        .userName("alice")
                        .password("ResetPass123!")
                        .confirmPassword("ResetPass123!")
                        .build());
        assertThat(existing.currentTokenVersion()).isEqualTo(3L);

        assertThatThrownBy(() ->
                        service.changePassword(
                                PasswordRequest.builder()
                                        .userName("alice")
                                        .password("ResetPass456!")
                                        .confirmPassword("ResetPass456!")
                                        .build()))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INVALID_TOKEN);

        // Inactive user cannot change password
        existing.setIsActive(false);
        assertThatThrownBy(() ->
                        service.changePassword(
                                PasswordRequest.builder()
                                        .userName("alice")
                                        .password("NewPassword123!")
                                        .confirmPassword("NewPassword123!")
                                        .build()))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.USER_NOT_ACTIVE);

        // Uniform resetPassword returns silently (no 404) for absent/inactive users and stores hashed token for active
        assertThatCode(() -> service.resetPassword("missing")).doesNotThrowAnyException();
        assertThatCode(() -> service.resetPassword("alice")).doesNotThrowAnyException();
        verify(passwordResetTokenRepository, never()).save(any());

        existing.setIsActive(true);
        service.resetPassword("alice");
        verify(passwordResetTokenRepository).save(any(PasswordResetTokenEntity.class));
    }

    @Test
    @DisplayName("Should cover null-role login rejection, admin signup roles, self update, and duplicate signup race")
    void shouldCoverAdditionalIdentityServiceBranches() {
        // Login with null persisted role fails closed with INVALID_CREDENTIALS
        IdentityEntity nullRoleUser =
                IdentityEntity.builder().userName("nullRoleUser").role(null).isActive(true).build();
        when(identityRepository.findByUserName("nullRoleUser")).thenReturn(nullRoleUser);
        assertThatThrownBy(() ->
                        service.login(LoginRequest.builder().userName("nullRoleUser").password("Password123!").build()))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INVALID_CREDENTIALS);

        // SUPER_USER signup with explicit APP_ADMIN role and null role
        SecurityContextHolder.getContext()
                .setAuthentication(
                        new UsernamePasswordAuthenticationToken(
                                "superadmin", null, List.of(new SimpleGrantedAuthority("ROLE_SUPER_USER"))));
        IdentityRequest adminCreate =
                IdentityRequest.builder()
                        .userName("newAdmin")
                        .email("newadmin@example.com")
                        .password("StrongPass123!")
                        .role(RoleType.APP_ADMIN)
                        .build();
        IdentityEntity adminEntity =
                IdentityEntity.builder().userName("newAdmin").role(RoleType.APP_ADMIN).isActive(true).build();
        when(identityRepository.findByUserName("newAdmin")).thenReturn(null);
        when(passwordEncoder.encode("StrongPass123!")).thenReturn("encoded");
        when(mapper.requestToEntity(adminCreate)).thenReturn(adminEntity);
        when(identityRepository.save(adminEntity)).thenReturn(adminEntity);
        when(mapper.entityToResponse(adminEntity))
                .thenReturn(IdentityResponse.builder().userName("newAdmin").role(RoleType.APP_ADMIN).build());
        assertThat(service.signup(adminCreate).role()).isEqualTo(RoleType.APP_ADMIN);

        IdentityRequest adminDefaultRole =
                IdentityRequest.builder()
                        .userName("defaultUser")
                        .email("default@example.com")
                        .password("StrongPass123!")
                        .role(null)
                        .build();
        IdentityEntity defaultEntity =
                IdentityEntity.builder().userName("defaultUser").role(RoleType.APP_USER).isActive(true).build();
        when(identityRepository.findByUserName("defaultUser")).thenReturn(null);
        when(mapper.requestToEntity(adminDefaultRole)).thenReturn(defaultEntity);
        when(identityRepository.save(defaultEntity)).thenReturn(defaultEntity);
        when(mapper.entityToResponse(defaultEntity))
                .thenReturn(IdentityResponse.builder().userName("defaultUser").role(RoleType.APP_USER).build());
        assertThat(service.signup(adminDefaultRole).role()).isEqualTo(RoleType.APP_USER);

        // Non-admin self update with unchanged role & unchanged isActive succeeds; changing email requires
        // currentPassword
        SecurityContextHolder.getContext()
                .setAuthentication(
                        new UsernamePasswordAuthenticationToken(
                                "bob", null, List.of(new SimpleGrantedAuthority("ROLE_APP_USER"))));
        IdentityEntity bob =
                IdentityEntity.builder()
                        .userName("bob")
                        .password("bob-encoded")
                        .role(RoleType.APP_USER)
                        .isActive(true)
                        .build();
        when(identityRepository.findByUserName("bob")).thenReturn(bob);
        when(identityRepository.save(bob)).thenReturn(bob);
        when(passwordEncoder.matches("BobCurrent1!", "bob-encoded")).thenReturn(true);
        when(mapper.entityToResponse(bob)).thenReturn(IdentityResponse.builder().userName("bob").build());

        assertThat(
                        service.updateAuthenticationDetails(
                                "bob", UpdateIdentityRequest.builder().role(RoleType.APP_USER).isActive(true).build()))
                .isNotNull();

        assertThatThrownBy(() ->
                        service.updateAuthenticationDetails(
                                "bob", UpdateIdentityRequest.builder().isActive(false).build()))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.ACCESS_DENIED);

        assertThatThrownBy(() ->
                        service.updateAuthenticationDetails(
                                "bob",
                                UpdateIdentityRequest.builder()
                                        .currentPassword("BobCurrent1!")
                                        .password("        ")
                                        .build()))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INVALID_CREDENTIALS_FORMAT);

        assertThatThrownBy(() ->
                        service.updateAuthenticationDetails(
                                "bob",
                                UpdateIdentityRequest.builder()
                                        .currentPassword("BobCurrent1!")
                                        .email("not-an-email")
                                        .build()))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INVALID_EMAIL_FORMAT);

        UpdateIdentityRequest validEmailReq =
                UpdateIdentityRequest.builder().currentPassword("BobCurrent1!").email("  Bob@Example.COM ").build();
        assertThat(service.updateAuthenticationDetails("bob", validEmailReq)).isNotNull();
        assertThat(bob.getEmail()).isEqualTo("bob@example.com");

        // Concurrent DuplicateKeyException on signup maps to DATA_EXISTS
        SecurityContextHolder.clearContext();
        IdentityRequest raceReq =
                IdentityRequest.builder()
                        .userName("racer")
                        .email("RACER@Example.com")
                        .password("StrongPass123!")
                        .build();
        IdentityEntity raceEntity = IdentityEntity.builder().userName("racer").build();
        when(identityRepository.findByUserName("racer")).thenReturn(null);
        when(passwordEncoder.encode("StrongPass123!")).thenReturn("encoded");
        when(mapper.requestToEntity(raceReq)).thenReturn(raceEntity);
        when(identityRepository.save(raceEntity)).thenThrow(new DuplicateKeyException("dup"));
        assertThatThrownBy(() -> service.signup(raceReq))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.DATA_EXISTS);
        assertThat(raceEntity.getEmail()).isEqualTo("racer@example.com");
    }

    @Test
    @DisplayName("Should sync bootstrap super user across missing, mismatched, inactive, aligned, and non-super roles")
    void shouldSyncBootstrapSuperUserAcrossStates() {
        IdentityRequest req =
                IdentityRequest.builder()
                        .userName("template_dev_admin")
                        .email("dev-admin@example.com")
                        .password("DevAdm1nStrongPass99")
                        .role(RoleType.SUPER_USER)
                        .isActive(true)
                        .build();

        // Missing user creates new SUPER_USER
        IdentityEntity createdEntity =
                IdentityEntity.builder()
                        .userName("template_dev_admin")
                        .role(RoleType.SUPER_USER)
                        .isActive(true)
                        .build();
        when(identityRepository.findByUserName("template_dev_admin")).thenReturn(null);
        when(passwordEncoder.encode("DevAdm1nStrongPass99")).thenReturn("new-hash");
        when(mapper.requestToEntity(req)).thenReturn(createdEntity);
        when(identityRepository.save(createdEntity)).thenReturn(createdEntity);
        when(mapper.entityToResponse(createdEntity))
                .thenReturn(
                        IdentityResponse.builder()
                                .userName("template_dev_admin")
                                .role(RoleType.SUPER_USER)
                                .isActive(true)
                                .build());
        assertThat(service.syncBootstrapSuperUser(req)).isTrue();

        // Non-SUPER_USER role is left untouched
        IdentityEntity appUser =
                IdentityEntity.builder()
                        .userName("template_dev_admin")
                        .role(RoleType.APP_USER)
                        .isActive(true)
                        .password("old-hash")
                        .build();
        when(identityRepository.findByUserName("template_dev_admin")).thenReturn(appUser);
        assertThat(service.syncBootstrapSuperUser(req)).isFalse();

        // Already matching password & active skips save
        IdentityEntity superUser =
                IdentityEntity.builder()
                        .userName("template_dev_admin")
                        .role(RoleType.SUPER_USER)
                        .isActive(true)
                        .password("new-hash")
                        .tokenVersion(2L)
                        .build();
        when(identityRepository.findByUserName("template_dev_admin")).thenReturn(superUser);
        when(passwordEncoder.matches("DevAdm1nStrongPass99", "new-hash")).thenReturn(true);
        assertThat(service.syncBootstrapSuperUser(req)).isFalse();

        // Mismatched password updates hash and increments tokenVersion
        superUser.setPassword("stale-hash");
        when(passwordEncoder.matches("DevAdm1nStrongPass99", "stale-hash")).thenReturn(false);
        when(identityRepository.save(superUser)).thenReturn(superUser);
        assertThat(service.syncBootstrapSuperUser(req)).isTrue();
        assertThat(superUser.getPassword()).isEqualTo("new-hash");
        assertThat(superUser.getTokenVersion()).isEqualTo(3L);

        // Inactive SUPER_USER with matching password is reactivated
        superUser.setPassword("new-hash");
        superUser.setIsActive(false);
        when(passwordEncoder.matches("DevAdm1nStrongPass99", "new-hash")).thenReturn(true);
        assertThat(service.syncBootstrapSuperUser(req)).isTrue();
        assertThat(superUser.getIsActive()).isTrue();
    }
}

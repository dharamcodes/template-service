package com.example.app.security;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.app.application.service.IdentityService;
import com.example.app.common.props.DefaultUserProps;
import com.example.app.exception.AppException;
import com.example.app.exception.constant.ErrorType;
import com.example.app.security.constant.RoleType;
import com.example.app.security.model.response.IdentityResponse;
import com.example.app.security.repository.IdentityRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;

class UserInitializerTest {

    @Test
    @DisplayName("Should throw INTERNAL_ERROR when default user properties are blank")
    void shouldThrowWhenPropertiesBlank() {
        IdentityService authService = mock(IdentityService.class);
        IdentityRepository identityRepository = mock(IdentityRepository.class);
        DefaultUserProps props = new DefaultUserProps(true, "", "", "");
        UserInitializer initializer = new UserInitializer(authService, identityRepository, props);

        assertThatThrownBy(() -> initializer.run(new DefaultApplicationArguments()))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorType())
                .isEqualTo(ErrorType.INTERNAL_ERROR);

        UserInitializer blankPassword =
                new UserInitializer(
                        authService,
                        identityRepository,
                        new DefaultUserProps(true, "admin", "   ", "admin@example.com"));
        assertThatThrownBy(() -> blankPassword.run(new DefaultApplicationArguments()))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorType())
                .isEqualTo(ErrorType.INTERNAL_ERROR);

        UserInitializer blankEmail =
                new UserInitializer(
                        authService, identityRepository, new DefaultUserProps(true, "admin", "StrongPass123!", ""));
        assertThatThrownBy(() -> blankEmail.run(new DefaultApplicationArguments()))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorType())
                .isEqualTo(ErrorType.INTERNAL_ERROR);

        verify(authService, never()).bootstrapSuperUser(any());
    }

    @Test
    @DisplayName("Should reject weak or disallowed default passwords")
    void shouldRejectWeakOrDisallowedPasswords() {
        IdentityService authService = mock(IdentityService.class);
        IdentityRepository identityRepository = mock(IdentityRepository.class);

        UserInitializer shortPassword =
                new UserInitializer(
                        authService,
                        identityRepository,
                        new DefaultUserProps(true, "devadmin", "Short123!", "dev@example.com"));
        assertThatThrownBy(() -> shortPassword.run(new DefaultApplicationArguments()))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorType())
                .isEqualTo(ErrorType.INVALID_CREDENTIALS_FORMAT);

        UserInitializer defaultPassword =
                new UserInitializer(
                        authService,
                        identityRepository,
                        new DefaultUserProps(true, "devadmin", "admin001", "dev@example.com"));
        assertThatThrownBy(() -> defaultPassword.run(new DefaultApplicationArguments()))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorType())
                .isEqualTo(ErrorType.INVALID_CREDENTIALS_FORMAT);

        verify(authService, never()).bootstrapSuperUser(any());
    }

    @Test
    @DisplayName("Should skip bootstrap when an active SUPER_USER already exists")
    void shouldSkipWhenActiveSuperUserExists() {
        IdentityService authService = mock(IdentityService.class);
        IdentityRepository identityRepository = mock(IdentityRepository.class);
        when(identityRepository.countByRoleAndIsActive(RoleType.SUPER_USER, true)).thenReturn(1L);

        UserInitializer initializer =
                new UserInitializer(
                        authService,
                        identityRepository,
                        new DefaultUserProps(true, "devadmin", "VeryStrongPass123!", "dev@example.com"));

        assertThatCode(() -> initializer.run(new DefaultApplicationArguments())).doesNotThrowAnyException();
        verify(authService, never()).bootstrapSuperUser(any());
    }

    @Test
    @DisplayName("Should bootstrap super user and gracefully handle AppException during initialization")
    void shouldBootstrapSuperUserAndHandleExisting() {
        IdentityService authService = mock(IdentityService.class);
        IdentityRepository identityRepository = mock(IdentityRepository.class);
        when(identityRepository.countByRoleAndIsActive(RoleType.SUPER_USER, true)).thenReturn(0L);
        DefaultUserProps props = new DefaultUserProps(true, "superadmin", "StrongPass123!", "admin@example.com");
        UserInitializer initializer = new UserInitializer(authService, identityRepository, props);

        when(authService.bootstrapSuperUser(any()))
                .thenReturn(
                        IdentityResponse.builder()
                                .userName("superadmin")
                                .role(RoleType.SUPER_USER)
                                .isActive(true)
                                .build());
        initializer.run(new DefaultApplicationArguments());
        verify(authService).bootstrapSuperUser(any());

        doThrow(new AppException(ErrorType.DATA_EXISTS)).when(authService).bootstrapSuperUser(any());
        assertThatCode(() -> initializer.run(new DefaultApplicationArguments())).doesNotThrowAnyException();

        doThrow(new AppException(ErrorType.INVALID_PARAMETER)).when(authService).bootstrapSuperUser(any());
        assertThatCode(() -> initializer.run(new DefaultApplicationArguments())).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Should sync existing dev super user password when syncPassword is enabled")
    void shouldSyncExistingSuperUserWhenSyncEnabled() {
        IdentityService authService = mock(IdentityService.class);
        IdentityRepository identityRepository = mock(IdentityRepository.class);
        when(identityRepository.countByRoleAndIsActive(RoleType.SUPER_USER, true)).thenReturn(1L);

        DefaultUserProps props = new DefaultUserProps(true, "devadmin", "VeryStrongPass123!", "dev@example.com", true);
        UserInitializer initializer = new UserInitializer(authService, identityRepository, props);

        when(authService.syncBootstrapSuperUser(any())).thenReturn(true, false);
        assertThatCode(() -> initializer.run(new DefaultApplicationArguments())).doesNotThrowAnyException();
        assertThatCode(() -> initializer.run(new DefaultApplicationArguments())).doesNotThrowAnyException();
        verify(authService, never()).bootstrapSuperUser(any());

        doThrow(new AppException(ErrorType.INVALID_PARAMETER)).when(authService).syncBootstrapSuperUser(any());
        assertThatCode(() -> initializer.run(new DefaultApplicationArguments())).doesNotThrowAnyException();
    }
}

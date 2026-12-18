package com.example.app.security;

import com.example.app.application.service.IdentityService;
import com.example.app.common.props.DefaultUserProps;
import com.example.app.exception.AppException;
import com.example.app.exception.constant.ErrorType;
import com.example.app.security.constant.RoleType;
import com.example.app.security.helper.IdentityContextUtils;
import com.example.app.security.model.request.IdentityRequest;
import com.example.app.security.repository.IdentityRepository;
import java.util.Locale;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Seeds (and optionally synchronizes in {@code dev}) the default super-user from externalized properties. */
@Slf4j
@Component
@Profile("dev")
@ConditionalOnProperty(prefix = "app.security.default-user", name = "enabled", havingValue = "true")
@RequiredArgsConstructor
public class UserInitializer implements ApplicationRunner {

    private static final int MIN_BOOTSTRAP_PASSWORD_LENGTH = 12;
    private static final Set<String> DISALLOWED_PASSWORDS = Set.of("admin", "admin001", "password", "changeme");

    private final IdentityService identityService;
    private final IdentityRepository identityRepository;
    private final DefaultUserProps defaultUserProps;

    @Override
    public void run(@NonNull ApplicationArguments args) {
        validateProps();
        try {
            ensureDefaultSuperUser();
        } catch (AppException ex) {
            log.error("Default Super User setup failed: {}", ex.getErrorType().name(), ex);
        }
    }

    private void ensureDefaultSuperUser() {
        var request = prepareUserDetails();
        if (identityRepository.countByRoleAndIsActive(RoleType.SUPER_USER, true) == 0) {
            var created = identityService.bootstrapSuperUser(request);
            log.info(
                    "Default Super User ensured for username '{}'",
                    IdentityContextUtils.sanitizeForLog(created.userName()));
            return;
        }
        if (!defaultUserProps.syncPassword()) {
            log.info("Active SUPER_USER already exists; skipping default super-user bootstrap");
            return;
        }
        String safeUsername = IdentityContextUtils.sanitizeForLog(request.userName());
        if (identityService.syncBootstrapSuperUser(request)) {
            log.info("Default Super User credentials synchronized for username '{}'", safeUsername);
        } else {
            log.debug("Default Super User credentials already aligned for username '{}'", safeUsername);
        }
    }

    private void validateProps() {
        if (!StringUtils.hasText(defaultUserProps.username())
                || !StringUtils.hasText(defaultUserProps.password())
                || !StringUtils.hasText(defaultUserProps.email())) {
            log.error("Missing required default-user properties for dev super-user bootstrap");
            throw new AppException(ErrorType.INTERNAL_ERROR);
        }
        String rawPassword = defaultUserProps.password();
        if (rawPassword.length() < MIN_BOOTSTRAP_PASSWORD_LENGTH
                || DISALLOWED_PASSWORDS.contains(rawPassword.trim().toLowerCase(Locale.ROOT))) {
            log.error("Rejected weak or default password for dev super-user bootstrap");
            throw new AppException(ErrorType.INVALID_CREDENTIALS_FORMAT);
        }
    }

    private IdentityRequest prepareUserDetails() {
        return IdentityRequest.builder()
                .userName(defaultUserProps.username().trim())
                .password(defaultUserProps.password())
                .email(defaultUserProps.email().trim())
                .role(RoleType.SUPER_USER)
                .isActive(Boolean.TRUE)
                .build();
    }
}

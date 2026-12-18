package com.example.app.security.helper;

import com.example.app.exception.AppException;
import com.example.app.exception.constant.ErrorType;
import com.example.app.security.constant.RoleType;
import com.example.app.security.constant.TokenType;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/** Security context helpers for fail-closed identity resolution, authorization checks, and log sanitization. */
@UtilityClass
public class IdentityContextUtils {

    private static final String ANONYMOUS_USER = "anonymousUser";
    private static final String ROLE_PREFIX = "ROLE_";
    private static final String PASSWORD_RESET_AUTHORITY = ROLE_PREFIX + TokenType.PASSWORD_RESET.getValue();
    private static final Pattern CONTROL_OR_FORMAT_CHARS = Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]");
    private static final int MAX_LOG_LENGTH = 128;

    /** Resolves the currently authenticated username if present and non-anonymous. */
    public Optional<String> currentAuthenticatedUsername() {
        Authentication authentication = getValidAuthentication();
        if (authentication == null || authentication.getName() == null || authentication.getName().isBlank()) {
            return Optional.empty();
        }
        return Optional.of(authentication.getName());
    }

    /** Resolves the currently authenticated username or fails closed with {@link ErrorType#INVALID_CREDENTIALS}. */
    public String requireAuthenticatedUsername() {
        return currentAuthenticatedUsername().orElseThrow(() -> new AppException(ErrorType.INVALID_CREDENTIALS));
    }

    /** Returns {@code true} if the current authenticated caller holds {@code APP_ADMIN} or {@code SUPER_USER}. */
    public boolean isAdminOrSuperUser() {
        return getHighestRole().map(role -> role.isAtLeast(RoleType.APP_ADMIN)).orElse(false);
    }

    /** Returns {@code true} if the current authenticated caller holds {@code SUPER_USER}. */
    public boolean isSuperUser() {
        return getHighestRole().map(role -> role == RoleType.SUPER_USER).orElse(false);
    }

    /** Resolves the highest persisted {@link RoleType} held by the authenticated caller, if any. */
    public Optional<RoleType> getHighestRole() {
        Authentication authentication = getValidAuthentication();
        if (authentication == null || authentication.getAuthorities().isEmpty()) {
            return Optional.empty();
        }
        RoleType highest = null;
        for (GrantedAuthority authority : authentication.getAuthorities()) {
            RoleType parsed = parseRoleAuthority(authority.getAuthority());
            if (parsed != null && (highest == null || parsed.outranks(highest))) {
                highest = parsed;
            }
        }
        return Optional.ofNullable(highest);
    }

    /** Returns {@code true} when authenticated specifically with a scoped password-reset token. */
    public boolean isPasswordResetAuthentication() {
        Authentication authentication = getValidAuthentication();
        if (authentication == null) {
            return false;
        }
        for (GrantedAuthority authority : authentication.getAuthorities()) {
            if (PASSWORD_RESET_AUTHORITY.equals(authority.getAuthority())) {
                return true;
            }
        }
        return false;
    }

    /** Returns the reset token JTI attached to a password-reset authentication, if present. */
    public Optional<String> getResetTokenId() {
        Authentication authentication = getValidAuthentication();
        if (authentication == null || !isPasswordResetAuthentication()) {
            return Optional.empty();
        }
        Object credentials = authentication.getCredentials();
        if (credentials instanceof String jti && !jti.isBlank()) {
            return Optional.of(jti);
        }
        return Optional.empty();
    }

    /** Enforces that the current caller matches {@code targetUsername} or holds admin/super-user privileges. */
    public void requireSelfOrAdmin(String targetUsername) {
        String currentUsername = requireAuthenticatedUsername();
        if (!currentUsername.equals(targetUsername) && !isAdminOrSuperUser()) {
            throw new AppException(ErrorType.ACCESS_DENIED);
        }
    }

    /** Strips all Unicode control/format characters (CR, LF, TAB, ANSI ESC, line separators) and bounds log length. */
    public String sanitizeForLog(String value) {
        if (value == null) {
            return null;
        }
        String cleaned = CONTROL_OR_FORMAT_CHARS.matcher(value).replaceAll("_");
        if (cleaned.length() > MAX_LOG_LENGTH) {
            return cleaned.substring(0, MAX_LOG_LENGTH) + "...";
        }
        return cleaned;
    }

    private static Authentication getValidAuthentication() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || !authentication.isAuthenticated()
                || Objects.equals(authentication.getPrincipal(), ANONYMOUS_USER)) {
            return null;
        }
        return authentication;
    }

    private static RoleType parseRoleAuthority(String rawAuthority) {
        if (rawAuthority == null || !rawAuthority.startsWith(ROLE_PREFIX)) {
            return null;
        }
        String roleName = rawAuthority.substring(ROLE_PREFIX.length());
        try {
            return RoleType.valueOf(roleName);
        } catch (IllegalArgumentException _) {
            return null;
        }
    }
}

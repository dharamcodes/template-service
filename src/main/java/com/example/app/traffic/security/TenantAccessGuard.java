package com.example.app.traffic.security;

import com.example.app.exception.AppException;
import com.example.app.exception.constant.ErrorType;
import com.example.app.security.constant.RoleType;
import com.example.app.security.helper.IdentityContextUtils;
import com.example.app.traffic.service.TenantMembershipService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Collections;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Fail-closed multi-tenant header, token-scope, RBAC, and active-membership guard. */
@Component
@RequiredArgsConstructor
public class TenantAccessGuard {

    public static final String TENANT_HEADER = "X-Tenant-Id";
    private static final Pattern TENANT_ID_PATTERN = Pattern.compile("^[a-z0-9][a-z0-9_-]{1,62}$");

    private final TenantMembershipService tenantMembershipService;

    /** Validates caller JWT, rejects reset tokens, normalizes {@code X-Tenant-Id}, and enforces tenant RBAC. */
    public String requireTenantAccess(String rawTenantId, RoleType minimumRole) {
        Objects.requireNonNull(minimumRole, "minimumRole must not be null");
        String username = IdentityContextUtils.requireAuthenticatedUsername();
        if (IdentityContextUtils.isPasswordResetAuthentication()) {
            throw new AppException(ErrorType.ACCESS_DENIED);
        }
        rejectMultiValueTenantHeader();
        String tenantId = normalizeAndValidateTenantId(rawTenantId);
        RoleType callerRole =
                IdentityContextUtils.getHighestRole().orElseThrow(() -> new AppException(ErrorType.ACCESS_DENIED));
        if (!callerRole.isAtLeast(minimumRole)) {
            throw new AppException(ErrorType.ACCESS_DENIED);
        }
        if (callerRole != RoleType.SUPER_USER && !tenantMembershipService.hasActiveMembership(tenantId, username)) {
            throw new AppException(ErrorType.ACCESS_DENIED);
        }
        return tenantId;
    }

    private static void rejectMultiValueTenantHeader() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes servletAttributes) {
            HttpServletRequest request = servletAttributes.getRequest();
            if (Collections.list(request.getHeaders(TENANT_HEADER)).size() > 1) {
                throw new AppException(ErrorType.INVALID_PARAMETER);
            }
        }
    }

    private static String normalizeAndValidateTenantId(String rawTenantId) {
        if (rawTenantId == null || rawTenantId.isBlank()) {
            throw new AppException(ErrorType.MISSING_PARAMETER);
        }
        String normalized = rawTenantId.trim().toLowerCase(Locale.ROOT);
        if (!TENANT_ID_PATTERN.matcher(normalized).matches()) {
            throw new AppException(ErrorType.INVALID_PARAMETER);
        }
        return normalized;
    }
}

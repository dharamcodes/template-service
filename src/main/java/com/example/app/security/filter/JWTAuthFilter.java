package com.example.app.security.filter;

import com.example.app.application.service.UserDetailService;
import com.example.app.exception.AppException;
import com.example.app.exception.constant.ErrorType;
import com.example.app.security.constant.RoleType;
import com.example.app.security.constant.TokenType;
import com.example.app.security.helper.IdentityContextUtils;
import com.example.app.security.helper.JwtTokenHelper;
import com.example.app.security.helper.SecurityErrorResponseWriter;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Slf4j
@Component
@RequiredArgsConstructor
public class JWTAuthFilter extends OncePerRequestFilter {

    private static final String AUTHORIZATION = "Authorization";
    private static final String BEARER = "Bearer ";
    private static final String ROLE_PREFIX = "ROLE_";
    private static final String PASSWORD_CHANGE_PATH = "/api/v1/auth/password";
    private static final String DEFAULT_TOKEN_ERROR_MESSAGE = "Invalid or expired token";

    private final UserDetailService userDetailService;

    @Value("${springdoc.swagger-ui.enabled:false}")
    private boolean docsEnabled;

    @Value("${server.port:8081}")
    private int serverPort;

    @Value("${management.server.port:${server.port:8081}}")
    private int managementPort;

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain)
            throws ServletException, IOException {
        String path = resolveServletPath(request);
        String authHeader = request.getHeader(AUTHORIZATION);
        if (isAlwaysBypassedPublicEndpoint(request, path) || authHeader == null || !authHeader.startsWith(BEARER)) {
            filterChain.doFilter(request, response);
            return;
        }

        if (!authenticateFromBearerHeader(request, response, path, authHeader)) {
            return;
        }

        // Executed outside authentication try/catch so downstream application exceptions are never masked as 401
        filterChain.doFilter(request, response);
    }

    private boolean authenticateFromBearerHeader(
            HttpServletRequest request, HttpServletResponse response, String path, String authHeader)
            throws IOException {
        try {
            String token = authHeader.substring(BEARER.length()).trim();
            Claims claims = JwtTokenHelper.getTokenBody(token);
            String username = claims.getSubject();
            if (username == null || username.isBlank()) {
                throw new AppException(ErrorType.INVALID_TOKEN);
            }

            boolean isResetToken = isPasswordResetToken(claims);
            if (isResetToken && !isPasswordChangeRequest(request.getMethod(), path)) {
                throw new AppException(ErrorType.ACCESS_DENIED);
            }

            if (SecurityContextHolder.getContext().getAuthentication() == null) {
                populateSecurityContext(request, claims, username, isResetToken);
            }
            return true;
        } catch (AppException ex) {
            writeAuthFailure(response, resolveStatus(ex.getErrorType()), ex.getErrorType(), resolveClientMessage(ex));
            return false;
        } catch (UsernameNotFoundException _) {
            writeAuthFailure(response, HttpStatus.UNAUTHORIZED, ErrorType.INVALID_TOKEN, DEFAULT_TOKEN_ERROR_MESSAGE);
            return false;
        } catch (RuntimeException ex) {
            log.warn(
                    "Authentication filter error on path '{}': {}",
                    IdentityContextUtils.sanitizeForLog(path),
                    IdentityContextUtils.sanitizeForLog(ex.getMessage()));
            writeAuthFailure(response, HttpStatus.UNAUTHORIZED, ErrorType.INVALID_TOKEN, DEFAULT_TOKEN_ERROR_MESSAGE);
            return false;
        }
    }

    private void populateSecurityContext(
            HttpServletRequest request, Claims claims, String username, boolean isResetToken) {
        UserDetails userDetails = userDetailService.loadUserByUsername(username);
        if (!userDetails.isEnabled()) {
            throw new AppException(ErrorType.USER_NOT_ACTIVE);
        }
        if (!JwtTokenHelper.validateToken(claims, userDetails)) {
            throw new AppException(ErrorType.INVALID_TOKEN);
        }

        List<SimpleGrantedAuthority> authorities;
        Object credentials = null;
        if (isResetToken) {
            String jti = claims.getId();
            if (jti == null || jti.isBlank()) {
                throw new AppException(ErrorType.INVALID_TOKEN);
            }
            authorities = List.of(new SimpleGrantedAuthority(ROLE_PREFIX + TokenType.PASSWORD_RESET.getValue()));
            credentials = jti;
        } else {
            RoleType dbRole = resolveRoleFromUserDetails(userDetails);
            authorities =
                    dbRole.expandedRoles().stream()
                            .map(roleType ->
                                    new SimpleGrantedAuthority(ROLE_PREFIX + roleType.getValue().toUpperCase()))
                            .toList();
        }

        var authenticationToken = new UsernamePasswordAuthenticationToken(userDetails, credentials, authorities);
        authenticationToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        SecurityContextHolder.getContext().setAuthentication(authenticationToken);
    }

    private static void writeAuthFailure(
            HttpServletResponse response, HttpStatus status, ErrorType errorType, String message) throws IOException {
        SecurityContextHolder.clearContext();
        String headerName = status == HttpStatus.UNAUTHORIZED ? "WWW-Authenticate" : null;
        String headerValue = status == HttpStatus.UNAUTHORIZED ? "Bearer" : null;
        SecurityErrorResponseWriter.write(response, status, errorType, message, headerName, headerValue);
    }

    private static HttpStatus resolveStatus(ErrorType errorType) {
        HttpStatus resolved = HttpStatus.resolve(errorType.getCode());
        return resolved != null ? resolved : HttpStatus.UNAUTHORIZED;
    }

    private static String resolveClientMessage(AppException ex) {
        return switch (ex.getErrorType()) {
            case ACCESS_DENIED -> "Access denied.";
            case SESSION_EXPIRED -> "Session expired.";
            case USER_NOT_ACTIVE -> "User not active.";
            default -> DEFAULT_TOKEN_ERROR_MESSAGE;
        };
    }

    private static boolean isPasswordResetToken(Claims claims) {
        String tokenType = claims.get(JwtTokenHelper.TOKEN_TYPE_CLAIM, String.class);
        return TokenType.PASSWORD_RESET.getValue().equals(tokenType);
    }

    private static boolean isPasswordChangeRequest(String method, String path) {
        return HttpMethod.PUT.matches(method) && PASSWORD_CHANGE_PATH.equals(path);
    }

    private RoleType resolveRoleFromUserDetails(UserDetails userDetails) {
        return userDetails.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(Objects::nonNull)
                .map(auth -> auth.startsWith(ROLE_PREFIX) ? auth.substring(ROLE_PREFIX.length()) : auth)
                .map(JWTAuthFilter::safeParseRoleType)
                .filter(Objects::nonNull)
                .findFirst()
                .orElseThrow(() -> new AppException(ErrorType.ACCESS_DENIED));
    }

    private static RoleType safeParseRoleType(String value) {
        try {
            return RoleType.valueOf(value);
        } catch (IllegalArgumentException _) {
            return null;
        }
    }

    private static String resolveServletPath(HttpServletRequest request) {
        String servletPath = request.getServletPath();
        return (servletPath != null && !servletPath.isEmpty()) ? servletPath : request.getRequestURI();
    }

    /**
     * Endpoints that never require JWT parsing. Note {@code POST /api/v1/auth/signup} intentionally allows optional
     * Bearer authentication so admins can provision privileged accounts over HTTP.
     */
    private boolean isAlwaysBypassedPublicEndpoint(HttpServletRequest request, String path) {
        if (path == null) {
            return false;
        }
        if (docsEnabled && isDocsPath(path)) {
            return true;
        }
        if (path.equals("/actuator/health") || path.startsWith("/actuator/health/") || path.equals("/error")) {
            return true;
        }
        if (isInternalManagementScrape(request, path)) {
            return true;
        }
        return HttpMethod.POST.matches(request.getMethod())
                && ("/api/v1/auth/login".equals(path) || path.startsWith("/api/v1/auth/reset-password/"));
    }

    private boolean isInternalManagementScrape(HttpServletRequest request, String path) {
        boolean dedicatedManagementPort = managementPort != serverPort && request.getLocalPort() == managementPort;
        return dedicatedManagementPort
                && (path.equals("/actuator/prometheus")
                        || path.startsWith("/actuator/prometheus/")
                        || path.equals("/actuator/info")
                        || path.startsWith("/actuator/info/"));
    }

    private static boolean isDocsPath(String path) {
        return path.equals("/swagger-ui.html")
                || path.startsWith("/swagger-ui/")
                || path.equals("/swagger-ui")
                || path.equals("/api-docs")
                || path.startsWith("/api-docs/")
                || path.equals("/v3/api-docs")
                || path.startsWith("/v3/api-docs/")
                || path.startsWith("/docs/")
                || path.startsWith("/webjars/");
    }
}

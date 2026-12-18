package com.example.app.security.filter;

import com.example.app.exception.constant.ErrorType;
import com.example.app.security.helper.IdentityContextUtils;
import com.example.app.security.helper.SecurityErrorResponseWriter;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Bounded per-client-IP fixed-window rate limiter protecting public authentication endpoints ({@code
 * /api/v1/auth/login}, {@code /api/v1/auth/signup}, {@code /api/v1/auth/reset-password/*}).
 */
@Slf4j
@Component
public class AuthRateLimitFilter extends OncePerRequestFilter {

    private static final long MAX_TRACKED_CLIENTS = 10_000L;

    private final boolean enabled;
    private final int maxRequests;
    private final long windowSeconds;
    private final String retryAfterHeaderValue;
    private final Cache<String, WindowCounter> counters;

    public AuthRateLimitFilter(
            @Value("${app.security.rate-limit.enabled:true}") boolean enabled,
            @Value("${app.security.rate-limit.max-requests:30}") int maxRequests,
            @Value("${app.security.rate-limit.window-seconds:60}") long windowSeconds) {
        this.enabled = enabled;
        this.maxRequests = Math.max(1, maxRequests);
        this.windowSeconds = Math.max(1L, windowSeconds);
        this.retryAfterHeaderValue = Long.toString(this.windowSeconds);
        this.counters =
                Caffeine.newBuilder()
                        .maximumSize(MAX_TRACKED_CLIENTS)
                        .expireAfterWrite(Duration.ofSeconds(this.windowSeconds))
                        .build();
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain)
            throws ServletException, IOException {
        if (!enabled || !isRateLimitedAuthEndpoint(request)) {
            filterChain.doFilter(request, response);
            return;
        }

        String clientKey = resolveClientKey(request);
        long nowEpochSecond = Instant.now().getEpochSecond();
        WindowCounter counter = counters.get(clientKey, _ -> new WindowCounter(nowEpochSecond));
        if (counter.incrementAndGet(nowEpochSecond, windowSeconds) > maxRequests) {
            log.warn(
                    "Rate limit exceeded for auth endpoint on client '{}'",
                    IdentityContextUtils.sanitizeForLog(clientKey));
            SecurityErrorResponseWriter.write(
                    response,
                    HttpStatus.TOO_MANY_REQUESTS,
                    ErrorType.TOO_MANY_REQUESTS,
                    "Too many requests.",
                    "Retry-After",
                    retryAfterHeaderValue);
            return;
        }

        filterChain.doFilter(request, response);
    }

    private boolean isRateLimitedAuthEndpoint(HttpServletRequest request) {
        if (!HttpMethod.POST.matches(request.getMethod())) {
            return false;
        }
        String servletPath = request.getServletPath();
        String path = (servletPath != null && !servletPath.isEmpty()) ? servletPath : request.getRequestURI();
        return path != null
                && ("/api/v1/auth/login".equals(path)
                        || "/api/v1/auth/signup".equals(path)
                        || path.startsWith("/api/v1/auth/reset-password/"));
    }

    private String resolveClientKey(HttpServletRequest request) {
        String remoteAddr = request.getRemoteAddr();
        return (remoteAddr != null && !remoteAddr.isBlank()) ? remoteAddr : "unknown";
    }

    private static final class WindowCounter {
        private volatile long windowStartEpochSecond;
        private final AtomicInteger count = new AtomicInteger(0);

        private WindowCounter(long startEpochSecond) {
            this.windowStartEpochSecond = startEpochSecond;
        }

        synchronized int incrementAndGet(long nowEpochSecond, long windowSizeSeconds) {
            if (nowEpochSecond - windowStartEpochSecond >= windowSizeSeconds) {
                windowStartEpochSecond = nowEpochSecond;
                count.set(0);
            }
            return count.incrementAndGet();
        }
    }
}

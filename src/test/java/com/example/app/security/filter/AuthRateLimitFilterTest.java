package com.example.app.security.filter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class AuthRateLimitFilterTest {

    @Test
    @DisplayName("Should allow requests up to maxRequests and return 429 E0014 with Retry-After on overflow")
    void shouldRateLimitAuthEndpointsPerClientIp() throws Exception {
        AuthRateLimitFilter filter = new AuthRateLimitFilter(true, 2, 60);
        FilterChain chain = mock(FilterChain.class);

        for (int i = 0; i < 2; i++) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/auth/login");
            req.setServletPath("/api/v1/auth/login");
            req.setRemoteAddr("192.0.2.10");
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(req, res, chain);
            assertThat(res.getStatus()).isEqualTo(200);
        }

        // 3rd request from same IP -> 429 E0014
        MockHttpServletRequest blockedReq = new MockHttpServletRequest("POST", "/api/v1/auth/signup");
        blockedReq.setServletPath("/api/v1/auth/signup");
        blockedReq.setRemoteAddr("192.0.2.10");
        MockHttpServletResponse blockedRes = new MockHttpServletResponse();
        filter.doFilter(blockedReq, blockedRes, chain);

        assertThat(blockedRes.getStatus()).isEqualTo(429);
        assertThat(blockedRes.getHeader("Retry-After")).isEqualTo("60");
        assertThat(blockedRes.getContentAsString()).contains("E0014");

        // Different IP is tracked independently
        MockHttpServletRequest otherIpReq = new MockHttpServletRequest("POST", "/api/v1/auth/reset-password/alice");
        otherIpReq.setServletPath("/api/v1/auth/reset-password/alice");
        otherIpReq.setRemoteAddr("192.0.2.99");
        MockHttpServletResponse otherIpRes = new MockHttpServletResponse();
        filter.doFilter(otherIpReq, otherIpRes, chain);
        assertThat(otherIpRes.getStatus()).isEqualTo(200);

        verify(chain, times(3)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("Should bypass non-auth paths, GET methods, and disabled filter")
    void shouldBypassNonAuthOrDisabledFilter() throws Exception {
        AuthRateLimitFilter enabledFilter = new AuthRateLimitFilter(true, 1, 60);
        FilterChain chain = mock(FilterChain.class);

        MockHttpServletRequest getReq = new MockHttpServletRequest("GET", "/api/v1/account");
        getReq.setServletPath("/api/v1/account");
        enabledFilter.doFilter(getReq, new MockHttpServletResponse(), chain);

        MockHttpServletRequest postOther = new MockHttpServletRequest("POST", "/api/v1/account");
        postOther.setServletPath("/api/v1/account");
        enabledFilter.doFilter(postOther, new MockHttpServletResponse(), chain);

        AuthRateLimitFilter disabledFilter = new AuthRateLimitFilter(false, 1, 60);
        for (int i = 0; i < 3; i++) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/auth/login");
            req.setServletPath("/api/v1/auth/login");
            req.setRemoteAddr("");
            MockHttpServletResponse res = new MockHttpServletResponse();
            disabledFilter.doFilter(req, res, chain);
            assertThat(res.getStatus()).isEqualTo(200);
        }

        verify(chain, times(5)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }
}

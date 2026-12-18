package com.example.app.security.filter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.app.application.service.UserDetailService;
import com.example.app.security.constant.RoleType;
import com.example.app.security.constant.TokenType;
import com.example.app.security.helper.JwtTokenHelper;
import com.example.app.security.helper.VersionedUserDetails;
import jakarta.servlet.FilterChain;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.test.util.ReflectionTestUtils;

class JWTAuthFilterTest {

    private static final SecretKey TEST_KEY =
            new SecretKeySpec(
                    "TestJwtSecretKeyWithEnoughLength32Bytes!".getBytes(StandardCharsets.UTF_8), "HmacSHA256");

    private UserDetailService userDetailService;
    private JWTAuthFilter filter;
    private FilterChain filterChain;

    @BeforeEach
    void setUp() {
        JwtTokenHelper.configure(TEST_KEY, 60L, 15L);
        userDetailService = mock(UserDetailService.class);
        filter = new JWTAuthFilter(userDetailService);
        ReflectionTestUtils.setField(filter, "docsEnabled", false);
        ReflectionTestUtils.setField(filter, "serverPort", 8081);
        ReflectionTestUtils.setField(filter, "managementPort", 8081);
        filterChain = mock(FilterChain.class);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Should NOT bypass JWT validation for protected paths containing /login substring")
    void shouldNotBypassSubstringLoginPath() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/account/login");
        request.setServletPath("/api/v1/account/login");
        request.addHeader("Authorization", "Bearer invalid.jwt.token");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, filterChain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader("WWW-Authenticate")).isEqualTo("Bearer");
        verifyNoInteractions(filterChain);
    }

    @Test
    @DisplayName("Should skip filter for exact public login, health, and dedicated management-port actuator endpoints")
    void shouldSkipExactPublicEndpoints() throws Exception {
        ReflectionTestUtils.setField(filter, "managementPort", 8082);

        MockHttpServletRequest loginReq = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        loginReq.setServletPath("/api/v1/auth/login");
        MockHttpServletResponse loginRes = new MockHttpServletResponse();
        filter.doFilter(loginReq, loginRes, filterChain);

        MockHttpServletRequest healthReq = new MockHttpServletRequest("GET", "/actuator/health");
        healthReq.setServletPath("/actuator/health");
        MockHttpServletResponse healthRes = new MockHttpServletResponse();
        filter.doFilter(healthReq, healthRes, filterChain);

        MockHttpServletRequest prometheusReq = new MockHttpServletRequest("GET", "/actuator/prometheus");
        prometheusReq.setServletPath("/actuator/prometheus");
        prometheusReq.setLocalPort(8082);
        MockHttpServletResponse prometheusRes = new MockHttpServletResponse();
        filter.doFilter(prometheusReq, prometheusRes, filterChain);

        MockHttpServletRequest infoReq = new MockHttpServletRequest("GET", "/actuator/info");
        infoReq.setServletPath("/actuator/info");
        infoReq.setLocalPort(8082);
        MockHttpServletResponse infoRes = new MockHttpServletResponse();
        filter.doFilter(infoReq, infoRes, filterChain);

        verify(filterChain).doFilter(loginReq, loginRes);
        verify(filterChain).doFilter(healthReq, healthRes);
        verify(filterChain).doFilter(prometheusReq, prometheusRes);
        verify(filterChain).doFilter(infoReq, infoRes);
    }

    @Test
    @DisplayName("Should NOT bypass JWT validation for /actuator/prometheus on public port or docs when disabled")
    void shouldNotBypassPrometheusOnPublicPortOrDocsWhenDisabled() throws Exception {
        MockHttpServletRequest promPublicReq = new MockHttpServletRequest("GET", "/actuator/prometheus");
        promPublicReq.setServletPath("/actuator/prometheus");
        promPublicReq.setLocalPort(8081);
        promPublicReq.addHeader("Authorization", "Bearer invalid.jwt.token");
        MockHttpServletResponse promPublicRes = new MockHttpServletResponse();
        filter.doFilter(promPublicReq, promPublicRes, filterChain);
        assertThat(promPublicRes.getStatus()).isEqualTo(401);

        MockHttpServletRequest docsDisabledReq = new MockHttpServletRequest("GET", "/docs/openapi.json");
        docsDisabledReq.setServletPath("/docs/openapi.json");
        docsDisabledReq.addHeader("Authorization", "Bearer invalid.jwt.token");
        MockHttpServletResponse docsDisabledRes = new MockHttpServletResponse();
        filter.doFilter(docsDisabledReq, docsDisabledRes, filterChain);
        assertThat(docsDisabledRes.getStatus()).isEqualTo(401);
        verifyNoInteractions(filterChain);
    }

    @Test
    @DisplayName("Should authenticate optional Bearer token on POST /api/v1/auth/signup for admin provisioning")
    void shouldAuthenticateOptionalBearerOnSignup() throws Exception {
        String adminToken = JwtTokenHelper.generateAccessToken("superadmin", RoleType.SUPER_USER, 0L);
        when(userDetailService.loadUserByUsername("superadmin"))
                .thenReturn(
                        User.builder()
                                .username("superadmin")
                                .password("hash")
                                .roles(RoleType.SUPER_USER.getValue())
                                .build());

        MockHttpServletRequest signupReq = new MockHttpServletRequest("POST", "/api/v1/auth/signup");
        signupReq.setServletPath("/api/v1/auth/signup");
        signupReq.addHeader("Authorization", "Bearer " + adminToken);
        MockHttpServletResponse signupRes = new MockHttpServletResponse();

        filter.doFilter(signupReq, signupRes, filterChain);

        verify(filterChain).doFilter(signupReq, signupRes);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication().getAuthorities())
                .extracting("authority")
                .contains("ROLE_SUPER_USER");
    }

    @Test
    @DisplayName("Should authenticate valid user and expand hierarchical roles from DB UserDetails")
    void shouldAuthenticateValidAccessTokenWithDbRole() throws Exception {
        String token = JwtTokenHelper.generateToken("adminUser", Map.of("role", "APP_USER"));
        when(userDetailService.loadUserByUsername("adminUser"))
                .thenReturn(
                        User.builder()
                                .username("adminUser")
                                .password("hash")
                                .roles(RoleType.SUPER_USER.getValue())
                                .build());

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/account");
        request.setServletPath("/api/v1/account");
        request.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication().getAuthorities())
                .extracting("authority")
                .contains("ROLE_APP_USER", "ROLE_APP_MANAGER", "ROLE_APP_ADMIN", "ROLE_SUPER_USER");

        SecurityContextHolder.clearContext();
        when(userDetailService.loadUserByUsername("mgrUser"))
                .thenReturn(
                        User.builder()
                                .username("mgrUser")
                                .password("hash")
                                .roles(RoleType.APP_MANAGER.getValue())
                                .build());
        MockHttpServletRequest mgrReq = new MockHttpServletRequest("GET", "/api/v1/account");
        mgrReq.setServletPath("/api/v1/account");
        mgrReq.addHeader("Authorization", "Bearer " + JwtTokenHelper.generateToken("mgrUser", Map.of()));
        filter.doFilter(mgrReq, new MockHttpServletResponse(), filterChain);
        assertThat(SecurityContextHolder.getContext().getAuthentication().getAuthorities())
                .extracting("authority")
                .contains("ROLE_APP_USER", "ROLE_APP_MANAGER");

        SecurityContextHolder.clearContext();
        when(userDetailService.loadUserByUsername("admUser"))
                .thenReturn(
                        User.builder()
                                .username("admUser")
                                .password("hash")
                                .roles(RoleType.APP_ADMIN.getValue())
                                .build());
        MockHttpServletRequest admReq = new MockHttpServletRequest("GET", "/api/v1/account");
        admReq.setServletPath("/api/v1/account");
        admReq.addHeader("Authorization", "Bearer " + JwtTokenHelper.generateToken("admUser", Map.of()));
        filter.doFilter(admReq, new MockHttpServletResponse(), filterChain);
        assertThat(SecurityContextHolder.getContext().getAuthentication().getAuthorities())
                .extracting("authority")
                .contains("ROLE_APP_USER", "ROLE_APP_MANAGER", "ROLE_APP_ADMIN");
    }

    @Test
    @DisplayName("Should reject blank subject, revoked tokenVersion, and 5-segment JWE tokens")
    void shouldRejectBlankSubjectVersionMismatchAndJwe() throws Exception {
        String noSubToken = JwtTokenHelper.generateToken("", Map.of("role", "APP_USER"));
        MockHttpServletRequest noSubReq = new MockHttpServletRequest("GET", "/api/v1/account");
        noSubReq.setServletPath("/api/v1/account");
        noSubReq.addHeader("Authorization", "Bearer " + noSubToken);
        MockHttpServletResponse noSubRes = new MockHttpServletResponse();
        filter.doFilter(noSubReq, noSubRes, filterChain);
        assertThat(noSubRes.getStatus()).isEqualTo(401);

        // Stale tokenVersion (token ver=0 vs DB ver=2) -> 401
        String staleToken = JwtTokenHelper.generateAccessToken("alice", RoleType.APP_USER, 0L);
        when(userDetailService.loadUserByUsername("alice")).thenReturn(new TestVersionedUser("alice", 2L, true));
        MockHttpServletRequest staleReq = new MockHttpServletRequest("GET", "/api/v1/account");
        staleReq.setServletPath("/api/v1/account");
        staleReq.addHeader("Authorization", "Bearer " + staleToken);
        MockHttpServletResponse staleRes = new MockHttpServletResponse();
        filter.doFilter(staleReq, staleRes, filterChain);
        assertThat(staleRes.getStatus()).isEqualTo(401);

        // 5-segment JWE token rejected before JJWT parse
        MockHttpServletRequest jweReq = new MockHttpServletRequest("GET", "/api/v1/account");
        jweReq.setServletPath("/api/v1/account");
        jweReq.addHeader("Authorization", "Bearer a.b.c.d.e");
        MockHttpServletResponse jweRes = new MockHttpServletResponse();
        filter.doFilter(jweReq, jweRes, filterChain);
        assertThat(jweRes.getStatus()).isEqualTo(401);
    }

    @Test
    @DisplayName("Should restrict PASSWORD_RESET tokens strictly to PUT /api/v1/auth/password and attach jti")
    void shouldRestrictResetTokenToPasswordEndpoint() throws Exception {
        String resetToken = JwtTokenHelper.generateResetPasswordToken("alice", "jti-12345");

        MockHttpServletRequest blockedReq = new MockHttpServletRequest("GET", "/api/v1/account");
        blockedReq.setServletPath("/api/v1/account");
        blockedReq.addHeader("Authorization", "Bearer " + resetToken);
        MockHttpServletResponse blockedRes = new MockHttpServletResponse();

        filter.doFilter(blockedReq, blockedRes, filterChain);
        assertThat(blockedRes.getStatus()).isEqualTo(403);

        when(userDetailService.loadUserByUsername("alice"))
                .thenReturn(User.builder().username("alice").password("hash").roles("APP_USER").build());

        MockHttpServletRequest allowedReq = new MockHttpServletRequest("PUT", "/api/v1/auth/password");
        allowedReq.setServletPath("/api/v1/auth/password");
        allowedReq.addHeader("Authorization", "Bearer " + resetToken);
        MockHttpServletResponse allowedRes = new MockHttpServletResponse();

        filter.doFilter(allowedReq, allowedRes, filterChain);
        verify(filterChain).doFilter(allowedReq, allowedRes);
        assertThat(SecurityContextHolder.getContext().getAuthentication().getAuthorities())
                .extracting("authority")
                .containsExactly("ROLE_" + TokenType.PASSWORD_RESET.getValue());
        assertThat(SecurityContextHolder.getContext().getAuthentication().getCredentials()).isEqualTo("jti-12345");
    }

    @Test
    @DisplayName("Should return 401 when user is disabled or missing")
    void shouldRejectDisabledOrMissingUser() throws Exception {
        String token = JwtTokenHelper.generateToken("ghost", Map.of("role", "APP_USER"));
        when(userDetailService.loadUserByUsername("ghost")).thenThrow(new UsernameNotFoundException("not found"));

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/account");
        request.setServletPath("/api/v1/account");
        request.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, filterChain);
        assertThat(response.getStatus()).isEqualTo(401);

        when(userDetailService.loadUserByUsername("disabledUser"))
                .thenReturn(
                        User.builder()
                                .username("disabledUser")
                                .password("hash")
                                .disabled(true)
                                .roles("APP_USER")
                                .build());
        String disabledToken = JwtTokenHelper.generateToken("disabledUser", Map.of("role", "APP_USER"));
        MockHttpServletRequest disabledReq = new MockHttpServletRequest("GET", "/api/v1/account");
        disabledReq.setServletPath("/api/v1/account");
        disabledReq.addHeader("Authorization", "Bearer " + disabledToken);
        MockHttpServletResponse disabledRes = new MockHttpServletResponse();

        filter.doFilter(disabledReq, disabledRes, filterChain);
        assertThat(disabledRes.getStatus()).isEqualTo(401);
    }

    @ParameterizedTest
    @CsvSource({
        "GET, /swagger-ui.html",
        "GET, /swagger-ui/index.html",
        "GET, /swagger-ui",
        "GET, /api-docs",
        "GET, /api-docs/swagger-config",
        "GET, /v3/api-docs",
        "GET, /v3/api-docs/group",
        "GET, /docs/openapi.json",
        "GET, /webjars/swagger-ui/bundle.js",
        "GET, /actuator/health/liveness",
        "GET, /error",
        "POST, /api/v1/auth/reset-password/alice"
    })
    @DisplayName("Should bypass JWT filter for configured public paths when docs are enabled")
    void shouldBypassAllPublicPathsWhenDocsEnabled(String method, String path) throws Exception {
        ReflectionTestUtils.setField(filter, "docsEnabled", true);
        MockHttpServletRequest req = new MockHttpServletRequest(method, path);
        req.setServletPath(path);
        MockHttpServletResponse res = new MockHttpServletResponse();

        filter.doFilter(req, res, filterChain);

        verify(filterChain).doFilter(req, res);
    }

    @Test
    @DisplayName("Should pass through when Authorization header is absent, non-Bearer, or context already populated")
    void shouldPassThroughWithoutBearerOrWithExistingAuth() throws Exception {
        MockHttpServletRequest noHeader = new MockHttpServletRequest("GET", "/api/v1/account");
        noHeader.setServletPath("");
        MockHttpServletResponse noHeaderRes = new MockHttpServletResponse();
        filter.doFilter(noHeader, noHeaderRes, filterChain);
        verify(filterChain).doFilter(noHeader, noHeaderRes);

        MockHttpServletRequest basicHeader = new MockHttpServletRequest("GET", "/api/v1/account");
        basicHeader.addHeader("Authorization", "Basic dXNlcjpwYXNz");
        MockHttpServletResponse basicRes = new MockHttpServletResponse();
        filter.doFilter(basicHeader, basicRes, filterChain);
        verify(filterChain).doFilter(basicHeader, basicRes);

        MockHttpServletRequest nullPathReq = new MockHttpServletRequest("GET", null);
        nullPathReq.setServletPath(null);
        MockHttpServletResponse nullPathRes = new MockHttpServletResponse();
        filter.doFilter(nullPathReq, nullPathRes, filterChain);
        verify(filterChain).doFilter(nullPathReq, nullPathRes);

        SecurityContextHolder.getContext()
                .setAuthentication(
                        new UsernamePasswordAuthenticationToken(
                                "alice", null, List.of(new SimpleGrantedAuthority("ROLE_APP_USER"))));
        String validToken = JwtTokenHelper.generateToken("alice", Map.of("role", "APP_USER"));
        MockHttpServletRequest alreadyAuth = new MockHttpServletRequest("GET", "/api/v1/account");
        alreadyAuth.setServletPath("/api/v1/account");
        alreadyAuth.addHeader("Authorization", "Bearer " + validToken);
        MockHttpServletResponse alreadyAuthRes = new MockHttpServletResponse();
        filter.doFilter(alreadyAuth, alreadyAuthRes, filterChain);
        verify(filterChain).doFilter(alreadyAuth, alreadyAuthRes);
        verifyNoInteractions(userDetailService);
    }

    @Test
    @DisplayName("Should fail closed on unknown DB role, handle auth errors, and not mask downstream exceptions")
    void shouldFailClosedOnUnknownRoleAndNotMaskDownstreamExceptions() throws Exception {
        // 1. Null subject claim
        String nullSubToken =
                signRawJwt(
                        "{\"alg\":\"HS256\",\"typ\":\"JWT\"}",
                        "{\"iss\":\""
                                + JwtTokenHelper.ISSUER
                                + "\",\"aud\":\""
                                + JwtTokenHelper.AUDIENCE
                                + "\",\"exp\":"
                                + (Instant.now().getEpochSecond() + 60)
                                + "}",
                        TEST_KEY);
        MockHttpServletRequest nullSubReq = new MockHttpServletRequest("GET", "/api/v1/account");
        nullSubReq.setServletPath("/api/v1/account");
        nullSubReq.addHeader("Authorization", "Bearer " + nullSubToken);
        MockHttpServletResponse nullSubRes = new MockHttpServletResponse();
        filter.doFilter(nullSubReq, nullSubRes, filterChain);
        assertThat(nullSubRes.getStatus()).isEqualTo(401);

        // 2. Unexpected RuntimeException from UserDetailService -> 401
        String aliceErrToken = JwtTokenHelper.generateToken("aliceErr", Map.of("role", "APP_USER"));
        when(userDetailService.loadUserByUsername("aliceErr")).thenThrow(new IllegalStateException("DB timeout"));
        MockHttpServletRequest errReq = new MockHttpServletRequest("GET", "/api/v1/account");
        errReq.setServletPath("/api/v1/account");
        errReq.addHeader("Authorization", "Bearer " + aliceErrToken);
        MockHttpServletResponse errRes = new MockHttpServletResponse();
        filter.doFilter(errReq, errRes, filterChain);
        assertThat(errRes.getStatus()).isEqualTo(401);

        // 3. Username mismatch causing JwtTokenHelper.validateToken to return false -> 401
        String aliceToken = JwtTokenHelper.generateToken("alice", Map.of("role", "APP_USER"));
        when(userDetailService.loadUserByUsername("alice"))
                .thenReturn(User.builder().username("differentUser").password("hash").roles("APP_USER").build());
        MockHttpServletRequest mismatchReq = new MockHttpServletRequest("GET", "/api/v1/account");
        mismatchReq.setServletPath("/api/v1/account");
        mismatchReq.addHeader("Authorization", "Bearer " + aliceToken);
        MockHttpServletResponse mismatchRes = new MockHttpServletResponse();
        filter.doFilter(mismatchReq, mismatchRes, filterChain);
        assertThat(mismatchRes.getStatus()).isEqualTo(401);

        // 4. Unknown authority fails closed with 403 ACCESS_DENIED (no fail-open to APP_USER)
        when(userDetailService.loadUserByUsername("alice"))
                .thenReturn(
                        User.builder()
                                .username("alice")
                                .password("hash")
                                .authorities(new SimpleGrantedAuthority("UNKNOWN_CUSTOM_ROLE"))
                                .build());
        MockHttpServletRequest unknownRoleReq = new MockHttpServletRequest("GET", "/api/v1/account");
        unknownRoleReq.setServletPath("/api/v1/account");
        unknownRoleReq.addHeader("Authorization", "Bearer " + aliceToken);
        MockHttpServletResponse unknownRoleRes = new MockHttpServletResponse();
        filter.doFilter(unknownRoleReq, unknownRoleRes, filterChain);
        assertThat(unknownRoleRes.getStatus()).isEqualTo(403);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();

        // 5. Reset token sent with PUT to non-password path -> 403
        String resetToken = JwtTokenHelper.generateResetPasswordToken("alice", "jti-999");
        MockHttpServletRequest wrongPutPath = new MockHttpServletRequest("PUT", "/api/v1/account");
        wrongPutPath.setServletPath("/api/v1/account");
        wrongPutPath.addHeader("Authorization", "Bearer " + resetToken);
        MockHttpServletResponse wrongPutRes = new MockHttpServletResponse();
        filter.doFilter(wrongPutPath, wrongPutRes, filterChain);
        assertThat(wrongPutRes.getStatus()).isEqualTo(403);

        // 6. Downstream RuntimeException propagates instead of being masked as 401
        when(userDetailService.loadUserByUsername("alice"))
                .thenReturn(User.builder().username("alice").password("hash").roles("APP_USER").build());
        MockHttpServletRequest downstreamReq = new MockHttpServletRequest("GET", "/api/v1/account");
        downstreamReq.setServletPath("/api/v1/account");
        downstreamReq.addHeader("Authorization", "Bearer " + aliceToken);
        MockHttpServletResponse downstreamRes = new MockHttpServletResponse();
        doThrow(new IllegalStateException("downstream failure"))
                .when(filterChain)
                .doFilter(downstreamReq, downstreamRes);

        assertThatThrownBy(() -> filter.doFilter(downstreamReq, downstreamRes, filterChain))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("downstream failure");
    }

    private static String signRawJwt(String headerJson, String payloadJson, SecretKey key) throws Exception {
        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        String signingInput =
                encoder.encodeToString(headerJson.getBytes(StandardCharsets.UTF_8))
                        + "."
                        + encoder.encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
        Mac mac = Mac.getInstance(JwtTokenHelper.HMAC_ALGORITHM);
        mac.init(key);
        byte[] sig = mac.doFinal(signingInput.getBytes(StandardCharsets.US_ASCII));
        return signingInput + "." + encoder.encodeToString(sig);
    }

    private record TestVersionedUser(String username, long tokenVersion, boolean enabled)
            implements VersionedUserDetails {
        @Override
        public Collection<? extends GrantedAuthority> getAuthorities() {
            return List.of(new SimpleGrantedAuthority("ROLE_APP_USER"));
        }

        @Override
        public String getPassword() {
            return "hash";
        }

        @Override
        public String getUsername() {
            return username;
        }

        @Override
        public boolean isEnabled() {
            return enabled;
        }
    }
}

package com.example.app.security.config;

import com.example.app.exception.constant.ErrorType;
import com.example.app.security.constant.TokenType;
import com.example.app.security.filter.AuthRateLimitFilter;
import com.example.app.security.filter.JWTAuthFilter;
import com.example.app.security.helper.SecurityErrorResponseWriter;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class AuthConfig {

    private static final String CSP_POLICY = "default-src 'none'; frame-ancestors 'none'";
    private static final String PERMISSIONS_POLICY = "geolocation=(), microphone=(), camera=()";

    private final AuthRateLimitFilter authRateLimitFilter;
    private final JWTAuthFilter jwtAuthFilter;

    @Value("${springdoc.swagger-ui.enabled:false}")
    private boolean docsEnabled;

    @Value("${server.port:8081}")
    private int serverPort;

    @Value("${management.server.port:${server.port:8081}}")
    private int managementPort;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, AuthenticationManager authenticationManager)
            throws Exception {
        return http.cors(Customizer.withDefaults())
                .csrf(AbstractHttpConfigurer::disable)
                .headers(headers ->
                        headers.contentSecurityPolicy(csp -> csp.policyDirectives(CSP_POLICY))
                                .referrerPolicy(referrer ->
                                        referrer.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
                                .permissionsPolicyHeader(permissions -> permissions.policy(PERMISSIONS_POLICY)))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(exceptions ->
                        exceptions
                                .authenticationEntryPoint(jsonAuthenticationEntryPoint())
                                .accessDeniedHandler(jsonAccessDeniedHandler()))
                .authorizeHttpRequests(auth -> {
                    auth.dispatcherTypeMatchers(DispatcherType.FORWARD, DispatcherType.ERROR).permitAll();
                    if (docsEnabled) {
                        auth.requestMatchers(
                                        "/swagger-ui.html",
                                        "/swagger-ui/**",
                                        "/swagger-ui",
                                        "/api-docs",
                                        "/api-docs/**",
                                        "/v3/api-docs",
                                        "/v3/api-docs/**",
                                        "/docs/**",
                                        "/webjars/**")
                                .permitAll();
                    }
                    if (managementPort != serverPort) {
                        auth.requestMatchers(dedicatedManagementScrapeMatcher()).permitAll();
                    }
                    auth.requestMatchers("/actuator/health", "/actuator/health/**", "/error")
                            .permitAll()
                            .requestMatchers("/actuator/**")
                            .hasAnyRole("APP_ADMIN", "SUPER_USER")
                            .requestMatchers(
                                    HttpMethod.POST,
                                    "/api/v1/auth/login",
                                    "/api/v1/auth/signup",
                                    "/api/v1/auth/reset-password/*")
                            .permitAll()
                            .requestMatchers(HttpMethod.PUT, "/api/v1/auth/password")
                            .hasAnyRole(
                                    "APP_USER",
                                    "APP_MANAGER",
                                    "APP_ADMIN",
                                    "SUPER_USER",
                                    TokenType.PASSWORD_RESET.getValue())
                            .anyRequest()
                            .hasAnyRole("APP_USER", "APP_MANAGER", "APP_ADMIN", "SUPER_USER");
                })
                .authenticationManager(authenticationManager)
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(authRateLimitFilter, JWTAuthFilter.class)
                .build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource(
            @Value("${app.security.cors.allowed-origins:}") List<String> allowedOrigins) {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(allowedOrigins != null ? List.copyOf(allowedOrigins) : List.of());
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Correlation-Id"));
        configuration.setAllowCredentials(false);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    private RequestMatcher dedicatedManagementScrapeMatcher() {
        return (HttpServletRequest request) -> {
            if (request.getLocalPort() != managementPort) {
                return false;
            }
            String servletPath = request.getServletPath();
            String path = (servletPath != null && !servletPath.isEmpty()) ? servletPath : request.getRequestURI();
            return path != null
                    && (path.equals("/actuator/prometheus")
                            || path.startsWith("/actuator/prometheus/")
                            || path.equals("/actuator/info")
                            || path.startsWith("/actuator/info/"));
        };
    }

    private AuthenticationEntryPoint jsonAuthenticationEntryPoint() {
        return (_, response, _) ->
                SecurityErrorResponseWriter.write(
                        response,
                        HttpStatus.UNAUTHORIZED,
                        ErrorType.INVALID_TOKEN,
                        "Invalid token.",
                        "WWW-Authenticate",
                        "Bearer");
    }

    private AccessDeniedHandler jsonAccessDeniedHandler() {
        return (_, response, _) ->
                SecurityErrorResponseWriter.write(
                        response, HttpStatus.FORBIDDEN, ErrorType.ACCESS_DENIED, "Access denied.");
    }
}

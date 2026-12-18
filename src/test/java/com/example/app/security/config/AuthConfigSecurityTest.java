package com.example.app.security.config;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.app.common.BaseTestSetup;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"springdoc.swagger-ui.enabled=false", "springdoc.api-docs.enabled=false"})
class AuthConfigSecurityTest extends BaseTestSetup {

    @Test
    @DisplayName("Should emit strict CSP, Referrer-Policy, Permissions-Policy, and fail-closed CORS headers")
    void shouldEmitHardenedSecurityHeadersAndFailClosedCors() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().string("Permissions-Policy", "geolocation=(), microphone=(), camera=()"));

        mockMvc.perform(
                        options("/api/v1/account/test")
                                .header("Origin", "https://evil.example.com")
                                .header("Access-Control-Request-Method", "GET"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    @DisplayName("Should restrict /actuator/prometheus and /actuator/info to admins on public port")
    void shouldRestrictActuatorPrometheusAndInfoToAdminsOnPublicPort() throws Exception {
        mockMvc.perform(get("/actuator/info"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("E0013"));

        mockMvc.perform(get("/actuator/info").header("Authorization", authToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("E0005"));

        mockMvc.perform(get("/actuator/info").header("Authorization", adminAuthToken)).andExpect(status().isOk());

        mockMvc.perform(get("/actuator/prometheus").header("Authorization", authToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("E0005"));
    }

    @Test
    @DisplayName("Should block Swagger UI and OpenAPI docs when springdoc.swagger-ui.enabled=false")
    void shouldBlockSwaggerAndDocsWhenDisabled() throws Exception {
        mockMvc.perform(get("/docs/openapi.json"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("E0013"));
        mockMvc.perform(get("/swagger-ui/index.html"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("E0013"));
    }
}

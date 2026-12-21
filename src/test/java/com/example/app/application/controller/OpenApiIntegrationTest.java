package com.example.app.application.controller;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.app.common.BaseTestSetup;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
class OpenApiIntegrationTest extends BaseTestSetup {

    @Test
    @DisplayName("GET /swagger-ui.html: Redirects to Swagger UI index.html")
    void testSwaggerUiRedirect() throws Exception {
        mockMvc.perform(get("/swagger-ui.html")).andExpect(status().is3xxRedirection());
    }

    @Test
    @DisplayName("GET /swagger-ui/index.html: Serves Swagger UI without NoResourceFoundException")
    void testSwaggerUiIndexLoads() throws Exception {
        mockMvc.perform(get("/swagger-ui/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("swagger-ui")));
    }

    @Test
    @DisplayName("GET /api-docs/swagger-config: Returns valid Swagger UI configuration with configured spec URLs")
    void testSwaggerConfig() throws Exception {
        mockMvc.perform(get("/api-docs/swagger-config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.urls").isArray())
                .andExpect(jsonPath("$.urls.length()").value(4))
                .andExpect(jsonPath("$.urls[0].url").value("/docs/openapi.json"))
                .andExpect(jsonPath("$.urls[1].url").value("/docs/auth-api.json"))
                .andExpect(jsonPath("$.urls[2].url").value("/docs/account-api.json"))
                .andExpect(jsonPath("$.urls[3].url").value("/docs/workflow-api.json"));
    }

    @Test
    @DisplayName("GET /docs/openapi.json: Serves static master OpenAPI 3.1 specification")
    void testMasterOpenApiSpec() throws Exception {
        mockMvc.perform(get("/docs/openapi.json"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.openapi").value("3.1.0"))
                .andExpect(jsonPath("$.info.title").value("Template Service API Catalog"));
    }

    @Test
    @DisplayName("GET /docs/auth-api.json: Serves static Authentication OpenAPI 3.1 specification")
    void testAuthApiSpec() throws Exception {
        mockMvc.perform(get("/docs/auth-api.json"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.openapi").value("3.1.0"))
                .andExpect(jsonPath("$.info.title").value("Template Service Authentication API"));
    }

    @Test
    @DisplayName("GET /docs/account-api.json: Serves static Account OpenAPI 3.1 specification")
    void testAccountApiSpec() throws Exception {
        mockMvc.perform(get("/docs/account-api.json"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.openapi").value("3.1.0"))
                .andExpect(jsonPath("$.info.title").value("Template Service Account Detail API"));
    }

    @Test
    @DisplayName("All static OpenAPI 3.1 JSON specifications contain zero duplicate keys")
    void testAllOpenApiSpecsHaveNoDuplicateKeys() throws Exception {
        JsonMapper strictMapper = JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();
        for (String specPath : List.of("/docs/openapi.json", "/docs/auth-api.json", "/docs/account-api.json")) {
            String body =
                    mockMvc.perform(get(specPath))
                            .andExpect(status().isOk())
                            .andReturn()
                            .getResponse()
                            .getContentAsString();
            strictMapper.readTree(body);
        }
    }
}

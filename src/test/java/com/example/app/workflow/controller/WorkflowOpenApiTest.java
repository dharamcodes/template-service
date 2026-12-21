package com.example.app.workflow.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.app.common.BaseTestSetup;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
class WorkflowOpenApiTest extends BaseTestSetup {

    @Test
    @DisplayName("GET /docs/workflow-api.json serves valid OpenAPI 3.1.0 spec with all 7 operations and AppErrorModel")
    void shouldServeWorkflowOpenApiSpecWithAllOperationsAndZeroDuplicateKeys() throws Exception {
        String body =
                mockMvc.perform(get("/docs/workflow-api.json"))
                        .andExpect(status().isOk())
                        .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                        .andExpect(jsonPath("$.openapi").value("3.1.0"))
                        .andExpect(jsonPath("$.info.title").value("Template Service Workflow Manager API"))
                        .andExpect(jsonPath("$.paths['/api/v1/workflows'].post").exists())
                        .andExpect(jsonPath("$.paths['/api/v1/workflows'].get").exists())
                        .andExpect(jsonPath("$.paths['/api/v1/workflows/{identifier}'].get").exists())
                        .andExpect(jsonPath("$.paths['/api/v1/workflows/{identifier}'].put").exists())
                        .andExpect(jsonPath("$.paths['/api/v1/workflows/{identifier}'].delete").exists())
                        .andExpect(jsonPath("$.paths['/api/v1/workflows/{identifier}/start'].post").exists())
                        .andExpect(jsonPath("$.paths['/api/v1/workflows/{identifier}/end'].post").exists())
                        .andExpect(jsonPath("$.components.schemas.AppErrorModel").exists())
                        .andExpect(jsonPath("$.components.schemas.WorkflowResponse").exists())
                        .andExpect(jsonPath("$.components.schemas.WorkflowPageResponse").exists())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        JsonMapper strictMapper = JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();
        strictMapper.readTree(body);
    }

    @Test
    @DisplayName("GET /docs/openapi.json unified catalog includes all 7 workflow operations")
    void shouldIncludeWorkflowOperationsInUnifiedOpenApiCatalog() throws Exception {
        mockMvc.perform(get("/docs/openapi.json"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/workflows'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/workflows'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/workflows/{identifier}'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/workflows/{identifier}'].put").exists())
                .andExpect(jsonPath("$.paths['/api/v1/workflows/{identifier}'].delete").exists())
                .andExpect(jsonPath("$.paths['/api/v1/workflows/{identifier}/start'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/workflows/{identifier}/end'].post").exists());
    }
}

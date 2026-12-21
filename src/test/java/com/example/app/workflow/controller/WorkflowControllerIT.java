package com.example.app.workflow.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.app.common.BaseTestSetup;
import com.example.app.security.constant.RoleType;
import com.example.app.security.model.request.IdentityRequest;
import com.example.app.workflow.model.request.CreateWorkflowRequest;
import com.example.app.workflow.model.request.UpdateWorkflowRequest;
import com.example.app.workflow.model.response.WorkflowResponse;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;

@SpringBootTest
@AutoConfigureMockMvc
class WorkflowControllerIT extends BaseTestSetup {

    private String otherUserToken;

    @BeforeEach
    void setupSecondaryUser() throws Exception {
        String otherUser = "other_" + uuid.substring(0, 8);
        mockMvc.perform(
                        post("/api/v1/auth/signup")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(
                                                IdentityRequest.builder()
                                                        .userName(otherUser)
                                                        .email(otherUser + "@example.com")
                                                        .password("TestPassword123")
                                                        .role(RoleType.APP_USER)
                                                        .isActive(true)
                                                        .build())))
                .andExpect(status().isOk());
        otherUserToken = loginAndGetBearerToken(otherUser, "TestPassword123");
    }

    @Test
    @DisplayName("Integration: Full CRUD lifecycle, duplicate 409, cache eviction, soft-delete, and name reuse")
    void shouldExecuteFullCrudLifecycleWithDuplicateAndReuse() throws Exception {
        Instant start = Instant.now().plus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MILLIS);
        Instant end = start.plus(1, ChronoUnit.HOURS);

        CreateWorkflowRequest createReq = new CreateWorkflowRequest("  Release Flow  ", "  v1  ", start, end);
        String createdJson =
                mockMvc.perform(
                                post("/api/v1/workflows")
                                        .header("Authorization", authToken)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(objectMapper.writeValueAsString(createReq)))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.identifier").isNotEmpty())
                        .andExpect(jsonPath("$.ownerUsername").value(uuid))
                        .andExpect(jsonPath("$.name").value("Release Flow"))
                        .andExpect(jsonPath("$.description").value("v1"))
                        .andExpect(jsonPath("$.state").value("SCHEDULED"))
                        .andExpect(jsonPath("$.substate").isEmpty())
                        .andExpect(jsonPath("$.isActive").value(true))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        WorkflowResponse created = objectMapper.readValue(createdJson, WorkflowResponse.class);

        // Duplicate active name (case-insensitive) -> 409 DATA_EXISTS
        mockMvc.perform(
                        post("/api/v1/workflows")
                                .header("Authorization", authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(
                                                new CreateWorkflowRequest("release flow", "dup", start, end))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("E0006"));

        // GET self -> 200 (populates cache)
        mockMvc.perform(get("/api/v1/workflows/{id}", created.identifier()).header("Authorization", authToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Release Flow"));

        // GET cross-user -> 403 ACCESS_DENIED; GET admin -> 200
        mockMvc.perform(get("/api/v1/workflows/{id}", created.identifier()).header("Authorization", otherUserToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("E0005"));
        mockMvc.perform(get("/api/v1/workflows/{id}", created.identifier()).header("Authorization", adminAuthToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.identifier").value(created.identifier()));

        // PUT self -> 200 and evicts cache so subsequent GET sees updated values
        UpdateWorkflowRequest updateReq =
                new UpdateWorkflowRequest("Release Flow v2", "updated", start, end.plus(30, ChronoUnit.MINUTES));
        mockMvc.perform(
                        put("/api/v1/workflows/{id}", created.identifier())
                                .header("Authorization", authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(updateReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Release Flow v2"));

        mockMvc.perform(get("/api/v1/workflows/{id}", created.identifier()).header("Authorization", authToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Release Flow v2"))
                .andExpect(jsonPath("$.description").value("updated"));

        // Cross-user DELETE -> 403; self DELETE -> 204; subsequent GET -> 404
        mockMvc.perform(delete("/api/v1/workflows/{id}", created.identifier()).header("Authorization", otherUserToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("E0005"));

        mockMvc.perform(delete("/api/v1/workflows/{id}", created.identifier()).header("Authorization", authToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/workflows/{id}", created.identifier()).header("Authorization", authToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("E0004"));

        // Reuse deleted name -> 201 Created
        String reusedJson =
                mockMvc.perform(
                                post("/api/v1/workflows")
                                        .header("Authorization", authToken)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                objectMapper.writeValueAsString(
                                                        new CreateWorkflowRequest(
                                                                "Release Flow v2", "reused", start, end))))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        WorkflowResponse reused = objectMapper.readValue(reusedJson, WorkflowResponse.class);
        assertThat(reused.identifier()).isNotEqualTo(created.identifier());
    }

    @Test
    @DisplayName("Integration: BVA validation, pagination/state filters, and unauthenticated 401")
    void shouldValidateBvaPaginationStateFiltersAndAuth() throws Exception {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);

        // Unauthenticated -> 401
        mockMvc.perform(get("/api/v1/workflows"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("E0013"));

        // Invalid window (< 2s) and oversized name (> 120) -> 400 VALIDATION_FAILED
        mockMvc.perform(
                        post("/api/v1/workflows")
                                .header("Authorization", authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(
                                                new CreateWorkflowRequest("Short", null, now, now.plusMillis(1999)))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0039"));

        mockMvc.perform(
                        post("/api/v1/workflows")
                                .header("Authorization", authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(
                                                new CreateWorkflowRequest(
                                                        "x".repeat(121), null, now, now.plusSeconds(10)))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0039"));

        // Create SCHEDULED, STARTED, and ENDED workflows
        createWorkflow("Scheduled One", now.plus(2, ChronoUnit.HOURS), now.plus(3, ChronoUnit.HOURS));
        WorkflowResponse started =
                createWorkflow("Started One", now.minus(10, ChronoUnit.MINUTES), now.plus(50, ChronoUnit.MINUTES));
        WorkflowResponse ended =
                createWorkflow("Ended One", now.minus(2, ChronoUnit.HOURS), now.minus(1, ChronoUnit.HOURS));

        // PUT window edit on STARTED -> 409; PUT on ENDED -> 409
        mockMvc.perform(
                        put("/api/v1/workflows/{id}", started.identifier())
                                .header("Authorization", authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(
                                                new UpdateWorkflowRequest(
                                                        "Started One",
                                                        "change window",
                                                        started.startTime(),
                                                        started.endTime().plusSeconds(60)))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("E0041"));

        mockMvc.perform(
                        put("/api/v1/workflows/{id}", ended.identifier())
                                .header("Authorization", authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(
                                                new UpdateWorkflowRequest(
                                                        "Ended Edit", null, ended.startTime(), ended.endTime()))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("E0041"));

        // Paginated and state-filtered list
        mockMvc.perform(get("/api/v1/workflows?page=0&size=2").header("Authorization", authToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));

        mockMvc.perform(get("/api/v1/workflows?state=STARTED").header("Authorization", authToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].state").value("STARTED"));

        mockMvc.perform(get("/api/v1/workflows?state=SCHEDULED").header("Authorization", authToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(get("/api/v1/workflows?state=ENDED").header("Authorization", authToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        // Pagination BVA & invalid state enum
        mockMvc.perform(get("/api/v1/workflows?page=-1").header("Authorization", authToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0039"));
        mockMvc.perform(get("/api/v1/workflows?size=0").header("Authorization", authToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0039"));
        mockMvc.perform(get("/api/v1/workflows?size=101").header("Authorization", authToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0039"));
        mockMvc.perform(get("/api/v1/workflows?state=INVALID").header("Authorization", authToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0001"));
    }

    @Test
    @DisplayName("Integration: Explicit start/end transitions, cache eviction, 409 conflicts, and BOLA 403/404")
    void shouldExecuteExplicitStartAndEndTransitionsWithCacheEvictionAndBola() throws Exception {
        Instant start = Instant.now().plus(2, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MILLIS);
        Instant end = start.plus(2, ChronoUnit.HOURS);

        WorkflowResponse scheduled = createWorkflow("Transition Flow", start, end);
        // Populate cache while SCHEDULED
        mockMvc.perform(get("/api/v1/workflows/{id}", scheduled.identifier()).header("Authorization", authToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("SCHEDULED"));

        // Cross-user start/end -> 403 ACCESS_DENIED
        mockMvc.perform(
                        post("/api/v1/workflows/{id}/start", scheduled.identifier())
                                .header("Authorization", otherUserToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("E0005"));

        // Missing workflow start -> 404 DATA_NOT_FOUND
        mockMvc.perform(post("/api/v1/workflows/nonexistent/start").header("Authorization", authToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("E0004"));

        // Start from SCHEDULED -> 200 STARTED / FIRST_HALF, cache evicted so GET reflects STARTED immediately
        mockMvc.perform(post("/api/v1/workflows/{id}/start", scheduled.identifier()).header("Authorization", authToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("STARTED"))
                .andExpect(jsonPath("$.substate").value("FIRST_HALF"))
                .andExpect(jsonPath("$.actualStartedAt").isNotEmpty());

        mockMvc.perform(get("/api/v1/workflows/{id}", scheduled.identifier()).header("Authorization", authToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("STARTED"))
                .andExpect(jsonPath("$.substate").value("FIRST_HALF"));

        // Start again -> 409 INVALID_STATE_TRANSITION (E0041)
        mockMvc.perform(post("/api/v1/workflows/{id}/start", scheduled.identifier()).header("Authorization", authToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("E0041"));

        // End from STARTED -> 200 ENDED, cache evicted so GET reflects ENDED immediately
        mockMvc.perform(post("/api/v1/workflows/{id}/end", scheduled.identifier()).header("Authorization", authToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("ENDED"))
                .andExpect(jsonPath("$.substate").isEmpty())
                .andExpect(jsonPath("$.actualEndedAt").isNotEmpty());

        mockMvc.perform(get("/api/v1/workflows/{id}", scheduled.identifier()).header("Authorization", authToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("ENDED"));

        // End again -> 409 INVALID_STATE_TRANSITION (E0041)
        mockMvc.perform(post("/api/v1/workflows/{id}/end", scheduled.identifier()).header("Authorization", authToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("E0041"));

        // End directly from SCHEDULED -> 200 ENDED
        WorkflowResponse directEnd = createWorkflow("Direct End Flow", start, end);
        mockMvc.perform(post("/api/v1/workflows/{id}/end", directEnd.identifier()).header("Authorization", authToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("ENDED"))
                .andExpect(jsonPath("$.substate").isEmpty());
    }

    private WorkflowResponse createWorkflow(String name, Instant start, Instant end) throws Exception {
        String body =
                mockMvc.perform(
                                post("/api/v1/workflows")
                                        .header("Authorization", authToken)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                objectMapper.writeValueAsString(
                                                        new CreateWorkflowRequest(name, "desc", start, end))))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return objectMapper.readValue(body, WorkflowResponse.class);
    }
}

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
import com.example.app.workflow.constant.EpisodeWorkflowState;
import com.example.app.workflow.model.entity.EpisodeWorkflowEntity;
import com.example.app.workflow.model.request.CreateEpisodeWorkflowRequest;
import com.example.app.workflow.model.request.UpdateEpisodeWorkflowRequest;
import com.example.app.workflow.repository.EpisodeWorkflowRepository;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

@SpringBootTest
@AutoConfigureMockMvc
class EpisodeWorkflowControllerIT extends BaseTestSetup {

    @Autowired private EpisodeWorkflowRepository repository;

    @AfterEach
    void cleanUpEpisodes() {
        repository.deleteAll();
    }

    @Test
    @DisplayName("CRUD & State Progression: POST 201 -> PUT WAITING -> PUT SCHEDULED -> GET/state/list -> DELETE 204")
    void shouldExecuteFullCrudAndStateProgressionLifecycle() throws Exception {
        String episodeId = "ep-" + UUID.randomUUID().toString().substring(0, 8);
        CreateEpisodeWorkflowRequest createReq =
                new CreateEpisodeWorkflowRequest(episodeId, "series-alpha", "  Episode One  ", 1, 1);

        mockMvc.perform(
                        post("/api/v1/episodes")
                                .header(HttpHeaders.AUTHORIZATION, authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.episodeId").value(episodeId))
                .andExpect(jsonPath("$.title").value("Episode One"))
                .andExpect(jsonPath("$.state").value("CREATED"))
                .andExpect(jsonPath("$.transitionHistory.length()").value(1));

        UpdateEpisodeWorkflowRequest toWaiting =
                new UpdateEpisodeWorkflowRequest(null, "Episode One Refined", null, null, null, null);
        mockMvc.perform(
                        put("/api/v1/episodes/{episodeId}", episodeId)
                                .header(HttpHeaders.AUTHORIZATION, authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(toWaiting)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("WAITING"))
                .andExpect(jsonPath("$.title").value("Episode One Refined"))
                .andExpect(jsonPath("$.transitionHistory.length()").value(2));

        Instant scheduledAt = Instant.now().plusSeconds(3600);
        UpdateEpisodeWorkflowRequest toScheduled =
                new UpdateEpisodeWorkflowRequest(null, null, null, null, scheduledAt, 1800L);
        mockMvc.perform(
                        put("/api/v1/episodes/{episodeId}", episodeId)
                                .header(HttpHeaders.AUTHORIZATION, authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(toScheduled)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("SCHEDULED"))
                .andExpect(jsonPath("$.durationSeconds").value(1800))
                .andExpect(jsonPath("$.endsAt").isNotEmpty())
                .andExpect(jsonPath("$.transitionHistory.length()").value(3));

        mockMvc.perform(get("/api/v1/episodes/{episodeId}", episodeId).header(HttpHeaders.AUTHORIZATION, authToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.episodeId").value(episodeId))
                .andExpect(jsonPath("$.state").value("SCHEDULED"));

        mockMvc.perform(
                        get("/api/v1/episodes/{episodeId}/state", episodeId)
                                .header(HttpHeaders.AUTHORIZATION, authToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.episodeId").value(episodeId))
                .andExpect(jsonPath("$.state").value("SCHEDULED"))
                .andExpect(jsonPath("$.serverTime").isNotEmpty());

        mockMvc.perform(
                        get("/api/v1/episodes")
                                .param("seriesId", "series-alpha")
                                .param("state", "SCHEDULED")
                                .param("page", "-1")
                                .param("size", "101")
                                .header(HttpHeaders.AUTHORIZATION, authToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(100))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].episodeId").value(episodeId));

        mockMvc.perform(delete("/api/v1/episodes/{episodeId}", episodeId).header(HttpHeaders.AUTHORIZATION, authToken))
                .andExpect(status().isNoContent());

        assertThat(repository.findByEpisodeId(episodeId)).isEmpty();
    }

    @Test
    @DisplayName(
            "State Guards & Conflicts: Rejects duplicate 409 E0006, partial schedule 400 E0039, PUT in PLAYING/COMPLETED 409 E0041")
    void shouldEnforceConflictAndStateGuards() throws Exception {
        String episodeId = "ep-" + UUID.randomUUID().toString().substring(0, 8);
        CreateEpisodeWorkflowRequest createReq =
                new CreateEpisodeWorkflowRequest(episodeId, "series-beta", "Pilot", 1, 1);

        mockMvc.perform(
                        post("/api/v1/episodes")
                                .header(HttpHeaders.AUTHORIZATION, authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isCreated());

        mockMvc.perform(
                        post("/api/v1/episodes")
                                .header(HttpHeaders.AUTHORIZATION, authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("E0006"));

        UpdateEpisodeWorkflowRequest partialSchedule =
                new UpdateEpisodeWorkflowRequest(null, null, null, null, Instant.now().plusSeconds(60), null);
        mockMvc.perform(
                        put("/api/v1/episodes/{episodeId}", episodeId)
                                .header(HttpHeaders.AUTHORIZATION, authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(partialSchedule)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0039"));

        EpisodeWorkflowEntity entity = repository.findByEpisodeId(episodeId).orElseThrow();
        entity.setState(EpisodeWorkflowState.PLAYING);
        repository.save(entity);

        UpdateEpisodeWorkflowRequest blockedUpdate =
                new UpdateEpisodeWorkflowRequest(null, "Should Fail", null, null, null, null);
        mockMvc.perform(
                        put("/api/v1/episodes/{episodeId}", episodeId)
                                .header(HttpHeaders.AUTHORIZATION, authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(blockedUpdate)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("E0041"));

        entity.setState(EpisodeWorkflowState.COMPLETED);
        repository.save(entity);

        mockMvc.perform(
                        put("/api/v1/episodes/{episodeId}", episodeId)
                                .header(HttpHeaders.AUTHORIZATION, authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(blockedUpdate)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("E0041"));
    }

    @Test
    @DisplayName(
            "BOLA & Security: 401 unauthenticated, 403 cross-user APP_USER, 200 SUPER_USER, APP_USER list self-scoped")
    void shouldEnforceAuthenticationAndBolaAuthorization() throws Exception {
        String episodeId = "ep-" + UUID.randomUUID().toString().substring(0, 8);
        CreateEpisodeWorkflowRequest createReq =
                new CreateEpisodeWorkflowRequest(episodeId, "series-sec", "Secret Episode", 1, 1);

        mockMvc.perform(
                        post("/api/v1/episodes")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(
                        post("/api/v1/episodes")
                                .header(HttpHeaders.AUTHORIZATION, authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isCreated());

        String otherUser = "other_" + UUID.randomUUID().toString().substring(0, 8);
        mockMvc.perform(
                        post("/api/v1/auth/signup")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(
                                                IdentityRequest.builder()
                                                        .userName(otherUser)
                                                        .email(otherUser + "@example.com")
                                                        .password("OtherPass123!")
                                                        .role(RoleType.APP_USER)
                                                        .isActive(true)
                                                        .build())))
                .andExpect(status().isOk());
        String otherToken = loginAndGetBearerToken(otherUser, "OtherPass123!");

        mockMvc.perform(get("/api/v1/episodes/{episodeId}", episodeId).header(HttpHeaders.AUTHORIZATION, otherToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("E0005"));

        mockMvc.perform(
                        get("/api/v1/episodes/{episodeId}/state", episodeId)
                                .header(HttpHeaders.AUTHORIZATION, otherToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("E0005"));

        mockMvc.perform(delete("/api/v1/episodes/{episodeId}", episodeId).header(HttpHeaders.AUTHORIZATION, otherToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("E0005"));

        mockMvc.perform(get("/api/v1/episodes").header(HttpHeaders.AUTHORIZATION, otherToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(
                        get("/api/v1/episodes/{episodeId}", episodeId)
                                .header(HttpHeaders.AUTHORIZATION, adminAuthToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.episodeId").value(episodeId));

        mockMvc.perform(get("/api/v1/episodes").header(HttpHeaders.AUTHORIZATION, adminAuthToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    @DisplayName("BVA & Validation: Rejects out-of-bounds DTO fields with 400 E0039 and missing/invalid IDs")
    void shouldRejectBoundaryViolationsAndNotFound() throws Exception {
        CreateEpisodeWorkflowRequest badSeason = new CreateEpisodeWorkflowRequest("ep-bva-1", "ser-1", "Title", 0, 1);
        CreateEpisodeWorkflowRequest badEpisodeMax =
                new CreateEpisodeWorkflowRequest("ep-bva-2", "ser-1", "Title", 1, 10001);
        CreateEpisodeWorkflowRequest badPattern = new CreateEpisodeWorkflowRequest("bad id!", "ser-1", "Title", 1, 1);

        mockMvc.perform(
                        post("/api/v1/episodes")
                                .header(HttpHeaders.AUTHORIZATION, authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(badSeason)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0039"));

        mockMvc.perform(
                        post("/api/v1/episodes")
                                .header(HttpHeaders.AUTHORIZATION, authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(badEpisodeMax)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0039"));

        mockMvc.perform(
                        post("/api/v1/episodes")
                                .header(HttpHeaders.AUTHORIZATION, authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(badPattern)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0039"));

        mockMvc.perform(
                        get("/api/v1/episodes/{episodeId}", "non-existent-id")
                                .header(HttpHeaders.AUTHORIZATION, authToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("E0004"));

        mockMvc.perform(get("/api/v1/episodes/{episodeId}", "bad id!").header(HttpHeaders.AUTHORIZATION, authToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0001"));
    }
}

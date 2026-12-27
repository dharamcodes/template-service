package com.example.app.traffic.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.app.common.BaseTestSetup;
import com.example.app.security.constant.RoleType;
import com.example.app.security.helper.JwtTokenHelper;
import com.example.app.security.model.request.IdentityRequest;
import com.example.app.traffic.model.request.TenantMembershipRequest;
import com.example.app.traffic.security.TenantAccessGuard;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;

@SpringBootTest
@AutoConfigureMockMvc
class TrafficMembershipControllerTest extends BaseTestSetup {

    private static final String BASE_PATH = "/api/v1/traffic/memberships";
    private static final String USER_CREDENTIAL = "MemberAuth123!";

    private String tenantAlpha;
    private String tenantBeta;
    private String alphaAdminUser;
    private String alphaAdminToken;

    @BeforeEach
    void setUpTenantsAndAdmin() throws Exception {
        String suffix = uuid.substring(0, 8);
        tenantAlpha = "tenant-alpha-" + suffix;
        tenantBeta = "tenant-beta-" + suffix;
        alphaAdminUser = "tadmin_" + suffix;

        IdentityRequest createAdmin =
                IdentityRequest.builder()
                        .userName(alphaAdminUser)
                        .email(alphaAdminUser + "@example.com")
                        .password(USER_CREDENTIAL)
                        .role(RoleType.APP_ADMIN)
                        .isActive(true)
                        .build();

        mockMvc.perform(
                        post("/api/v1/auth/signup")
                                .header("Authorization", adminAuthToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(createAdmin)))
                .andExpect(status().isOk());

        alphaAdminToken = loginAndGetBearerToken(alphaAdminUser, USER_CREDENTIAL);
    }

    @Test
    void endpoints_UnauthenticatedAndResetJwt_RejectedFailClosed() throws Exception {
        mockMvc.perform(get(BASE_PATH).header(TenantAccessGuard.TENANT_HEADER, tenantAlpha))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("E0013"));

        mockMvc.perform(
                        post(BASE_PATH)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new TenantMembershipRequest(uuid))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("E0013"));

        mockMvc.perform(delete(BASE_PATH + "/{username}", uuid).header(TenantAccessGuard.TENANT_HEADER, tenantAlpha))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("E0013"));

        String resetJwt =
                "Bearer " + JwtTokenHelper.generateResetPasswordToken(adminUserName, UUID.randomUUID().toString());
        mockMvc.perform(
                        get(BASE_PATH)
                                .header("Authorization", resetJwt)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("E0005"));
    }

    @Test
    void endpoints_HeaderMissingBlankRegexAndMultiValueBva_Return400() throws Exception {
        // Missing X-Tenant-Id -> 400 E0040
        mockMvc.perform(get(BASE_PATH).header("Authorization", adminAuthToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0040"));

        // Blank X-Tenant-Id -> 400 E0040
        mockMvc.perform(
                        get(BASE_PATH)
                                .header("Authorization", adminAuthToken)
                                .header(TenantAccessGuard.TENANT_HEADER, "   "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0040"));

        // Regex BVA: len 1, leading underscore, len 64 -> 400 E0001
        mockMvc.perform(
                        get(BASE_PATH)
                                .header("Authorization", adminAuthToken)
                                .header(TenantAccessGuard.TENANT_HEADER, "x"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0001"));

        mockMvc.perform(
                        get(BASE_PATH)
                                .header("Authorization", adminAuthToken)
                                .header(TenantAccessGuard.TENANT_HEADER, "_invalid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0001"));

        mockMvc.perform(
                        get(BASE_PATH)
                                .header("Authorization", adminAuthToken)
                                .header(TenantAccessGuard.TENANT_HEADER, "t" + "0".repeat(63)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0001"));

        // Multi-value X-Tenant-Id headers (both distinct and duplicate) -> 400 E0001
        mockMvc.perform(
                        get(BASE_PATH)
                                .header("Authorization", adminAuthToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha, tenantBeta))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0001"));

        mockMvc.perform(
                        get(BASE_PATH)
                                .header("Authorization", adminAuthToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha, tenantAlpha))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0001"));
    }

    @Test
    void superUserBootstrap_DuplicateConflict_CrossTenantBola_AndDeactivateCacheEviction() throws Exception {
        // Before bootstrap, APP_ADMIN has no membership in tenantAlpha -> 403 E0005
        mockMvc.perform(
                        get(BASE_PATH)
                                .header("Authorization", alphaAdminToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("E0005"));

        // SUPER_USER bootstraps APP_ADMIN into tenantAlpha (with uppercase/padded X-Tenant-Id normalization)
        mockMvc.perform(
                        post(BASE_PATH)
                                .header("Authorization", adminAuthToken)
                                .header(TenantAccessGuard.TENANT_HEADER, "  " + tenantAlpha.toUpperCase() + "  ")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new TenantMembershipRequest(alphaAdminUser))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantId").value(tenantAlpha))
                .andExpect(jsonPath("$.username").value(alphaAdminUser))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.updatedAt").isNotEmpty());

        // Duplicate membership in same tenant -> 409 E0006 via compound unique index
        mockMvc.perform(
                        post(BASE_PATH)
                                .header("Authorization", adminAuthToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new TenantMembershipRequest(alphaAdminUser))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("E0006"));

        // Bootstrapped APP_ADMIN immediately sees active membership (negative cache evicted) and adds APP_USER
        mockMvc.perform(
                        post(BASE_PATH)
                                .header("Authorization", alphaAdminToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new TenantMembershipRequest(uuid))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(uuid))
                .andExpect(jsonPath("$.active").value(true));

        // APP_ADMIN lists tenantAlpha with clamped pagination (page=-2, size=500 -> page=0, size=100)
        mockMvc.perform(
                        get(BASE_PATH)
                                .header("Authorization", alphaAdminToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .param("page", "-2")
                                .param("size", "500"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(100))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items.length()").value(2));

        // Cross-tenant BOLA: tenantAlpha APP_ADMIN cannot read/write/delete in tenantBeta -> 403 E0005
        mockMvc.perform(
                        get(BASE_PATH)
                                .header("Authorization", alphaAdminToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantBeta))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("E0005"));

        mockMvc.perform(
                        post(BASE_PATH)
                                .header("Authorization", alphaAdminToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantBeta)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new TenantMembershipRequest(uuid))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("E0005"));

        // Lower-role RBAC: APP_USER member of tenantAlpha cannot call membership admin endpoints -> 403 E0005
        mockMvc.perform(
                        get(BASE_PATH)
                                .header("Authorization", authToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("E0005"));

        // Same username can belong to tenantBeta independently (compound index isolation)
        mockMvc.perform(
                        post(BASE_PATH)
                                .header("Authorization", adminAuthToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantBeta)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new TenantMembershipRequest(uuid))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantId").value(tenantBeta));

        // Deactivating alphaAdminUser immediately evicts TENANT_MEMBERSHIPS cache -> next call fails 403 E0005
        String deactivatedJson =
                mockMvc.perform(
                                delete(BASE_PATH + "/{username}", alphaAdminUser)
                                        .header("Authorization", adminAuthToken)
                                        .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.active").value(false))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(deactivatedJson).contains(alphaAdminUser);

        mockMvc.perform(
                        get(BASE_PATH)
                                .header("Authorization", alphaAdminToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("E0005"));
    }

    @Test
    void validationAndNotFoundBounds_Return400And404() throws Exception {
        // Bean validation failure (@NotBlank, @Size(min=3)) -> 400 E0039
        mockMvc.perform(
                        post(BASE_PATH)
                                .header("Authorization", adminAuthToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new TenantMembershipRequest("ab"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0039"));

        // Padded whitespace passing @Size(min=3) before trim -> normalized < 3 -> 400 E0001
        mockMvc.perform(
                        post(BASE_PATH)
                                .header("Authorization", adminAuthToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new TenantMembershipRequest("  ab  "))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0001"));

        // Blank path variable on DELETE -> 400 E0001
        mockMvc.perform(
                        delete(BASE_PATH + "/{username}", "   ")
                                .header("Authorization", adminAuthToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0001"));

        // Missing membership on DELETE -> 404 E0004
        mockMvc.perform(
                        delete(BASE_PATH + "/{username}", "missing_member")
                                .header("Authorization", adminAuthToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("E0004"));
    }
}

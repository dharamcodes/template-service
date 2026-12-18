package com.example.app.application.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.app.common.BaseTestSetup;
import com.example.app.security.constant.RoleType;
import com.example.app.security.helper.JwtTokenHelper;
import com.example.app.security.model.entity.PasswordResetTokenEntity;
import com.example.app.security.model.request.IdentityRequest;
import com.example.app.security.model.request.LoginRequest;
import com.example.app.security.model.request.PasswordRequest;
import com.example.app.security.model.request.UpdateIdentityRequest;
import com.example.app.security.model.response.IdentityResponse;
import com.example.app.security.repository.PasswordResetTokenRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;

@SpringBootTest
@AutoConfigureMockMvc
class IdentityControllerTest extends BaseTestSetup {

    @Autowired private PasswordResetTokenRepository passwordResetTokenRepository;

    private IdentityRequest identityRequest;
    private LoginRequest loginRequest;

    @BeforeEach
    void setUp() {
        identityRequest =
                IdentityRequest.builder()
                        .userName(uuid)
                        .email(uuid + "@example.com")
                        .password("TestPassword123")
                        .role(RoleType.APP_USER)
                        .build();
        loginRequest = LoginRequest.builder().userName(uuid).password("TestPassword123").build();
    }

    @Test
    void testSignup_Success() throws Exception {
        String newUser = UUID.randomUUID().toString();
        IdentityRequest newSignup =
                IdentityRequest.builder()
                        .userName(newUser)
                        .email(newUser + "@example.com")
                        .password("TestPassword123")
                        .role(RoleType.APP_USER)
                        .build();

        String responseJson =
                mockMvc.perform(
                                post("/api/v1/auth/signup")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(objectMapper.writeValueAsString(newSignup)))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        IdentityResponse created = objectMapper.readValue(responseJson, IdentityResponse.class);
        assertEquals(Boolean.TRUE, created.isActive());
        assertEquals(newUser, created.userName());
        assertEquals(RoleType.APP_USER, created.role());
    }

    @Test
    void testSignup_Exception() throws Exception {
        mockMvc.perform(
                        post("/api/v1/auth/signup")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(identityRequest)))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());

        IdentityRequest blankUserName = identityRequest.toBuilder().userName("").build();
        mockMvc.perform(
                        post("/api/v1/auth/signup")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(blankUserName)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void testSignup_PrivilegeEscalation_Forbidden() throws Exception {
        String attacker = UUID.randomUUID().toString();
        IdentityRequest escalationRequest =
                IdentityRequest.builder()
                        .userName(attacker)
                        .email(attacker + "@example.com")
                        .password("TestPassword123")
                        .role(RoleType.SUPER_USER)
                        .isActive(true)
                        .build();

        mockMvc.perform(
                        post("/api/v1/auth/signup")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(escalationRequest)))
                .andExpect(status().isForbidden());
    }

    @Test
    void testGetByUserName_Success() throws Exception {
        mockMvc.perform(get("/api/v1/auth/find/{userName}", uuid).header("Authorization", authToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userName").value(uuid));
    }

    @Test
    void testGetByUserName_CrossUser_Forbidden() throws Exception {
        mockMvc.perform(get("/api/v1/auth/find/{userName}", "nonexistentUser").header("Authorization", authToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void testUpdateAuthenticationDetails_Success() throws Exception {
        UpdateIdentityRequest updatedRequest =
                UpdateIdentityRequest.builder()
                        .currentPassword("TestPassword123")
                        .password("newPassword123")
                        .isActive(true)
                        .build();

        mockMvc.perform(
                        put("/api/v1/auth/update/{userName}", uuid)
                                .header("Authorization", authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(updatedRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userName").value(uuid))
                .andExpect(jsonPath("$.isActive").value(true));

        // Previous JWT is immediately revoked by tokenVersion bump
        mockMvc.perform(get("/api/v1/auth/find/{userName}", uuid).header("Authorization", authToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("E0013"));

        // Verify password was encoded and remains usable for login
        mockMvc.perform(
                        post("/api/v1/auth/login")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(
                                                LoginRequest.builder()
                                                        .userName(uuid)
                                                        .password("newPassword123")
                                                        .build())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").exists());
    }

    @Test
    void testUpdateAuthenticationDetails_RoleEscalation_Forbidden() throws Exception {
        UpdateIdentityRequest escalateRole = UpdateIdentityRequest.builder().role(RoleType.SUPER_USER).build();

        mockMvc.perform(
                        put("/api/v1/auth/update/{userName}", uuid)
                                .header("Authorization", authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(escalateRole)))
                .andExpect(status().isForbidden());
    }

    @Test
    void testUpdateAuthenticationDetails_Exception() throws Exception {
        UpdateIdentityRequest updatedRequest =
                UpdateIdentityRequest.builder().password("irrelevant1").isActive(false).build();

        mockMvc.perform(
                        put("/api/v1/auth/update/{userName}", "nonexistentUser")
                                .header("Authorization", authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(updatedRequest)))
                .andExpect(status().isForbidden());
    }

    @Test
    void testLogin_Success() throws Exception {
        var loginResponse =
                mockMvc.perform(
                                post("/api/v1/auth/login")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(objectMapper.writeValueAsString(loginRequest)))
                        .andExpect(status().isOk());
        loginResponse.andExpect(jsonPath("$.token").exists());
    }

    @Test
    void testLogin_Exception() throws Exception {
        mockMvc.perform(
                        post("/api/v1/auth/login")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(LoginRequest.builder().build())))
                .andExpect(status().isBadRequest());

        mockMvc.perform(
                        post("/api/v1/auth/login")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(
                                                LoginRequest.builder()
                                                        .userName("missing_user_" + uuid)
                                                        .password("wrongpass")
                                                        .build())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("E0009"));

        mockMvc.perform(
                        post("/api/v1/auth/login")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(
                                                LoginRequest.builder().userName(uuid).password("wrongpass").build())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("E0009"));
    }

    @Test
    void testResetPassword_UniformAcceptedForKnownAndUnknownUsers() throws Exception {
        mockMvc.perform(post("/api/v1/auth/reset-password/{userName}", loginRequest.userName()))
                .andExpect(status().isAccepted());

        // Anti-enumeration: unknown user also receives uniform 202 Accepted
        mockMvc.perform(post("/api/v1/auth/reset-password/{userName}", UUID.randomUUID().toString()))
                .andExpect(status().isAccepted());
    }

    @Test
    void testChangePassword_SingleUseResetTokenAndSelfService() throws Exception {
        String jti = UUID.randomUUID().toString();
        seedResetToken(uuid, jti);
        var passwordResetToken = "Bearer " + JwtTokenHelper.generateResetPasswordToken(uuid, jti);

        PasswordRequest passwordRequest =
                PasswordRequest.builder()
                        .userName(uuid)
                        .password("NewPassword123!")
                        .confirmPassword("NewPassword123!")
                        .build();

        // First use succeeds
        mockMvc.perform(
                        put("/api/v1/auth/password")
                                .header("Authorization", passwordResetToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(passwordRequest)))
                .andExpect(status().isAccepted());

        // Single-use replay rejected with 401 E0013
        mockMvc.perform(
                        put("/api/v1/auth/password")
                                .header("Authorization", passwordResetToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(passwordRequest)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("E0013"));

        // Reset token must NOT grant access to normal user endpoints
        mockMvc.perform(get("/api/v1/account/sample").header("Authorization", passwordResetToken))
                .andExpect(status().isForbidden());

        // Self-service password change with access token requires currentPassword
        String freshToken = loginAndGetBearerToken(uuid, "NewPassword123!");
        PasswordRequest missingCurrent =
                PasswordRequest.builder()
                        .userName(uuid)
                        .password("AnotherPass123!")
                        .confirmPassword("AnotherPass123!")
                        .build();
        mockMvc.perform(
                        put("/api/v1/auth/password")
                                .header("Authorization", freshToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(missingCurrent)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0011"));

        PasswordRequest withCurrent =
                PasswordRequest.builder()
                        .userName(uuid)
                        .currentPassword("NewPassword123!")
                        .password("AnotherPass123!")
                        .confirmPassword("AnotherPass123!")
                        .build();
        mockMvc.perform(
                        put("/api/v1/auth/password")
                                .header("Authorization", freshToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(withCurrent)))
                .andExpect(status().isAccepted());
    }

    @Test
    void testChangePassword_Exception() throws Exception {
        String jti = UUID.randomUUID().toString();
        seedResetToken(uuid, jti);
        var passwordResetToken = "Bearer " + JwtTokenHelper.generateResetPasswordToken(uuid, jti);

        PasswordRequest passwordRequest =
                PasswordRequest.builder()
                        .userName(uuid)
                        .password("NewPassword123!")
                        .confirmPassword("NewPassword123")
                        .build();

        mockMvc.perform(
                        put("/api/v1/auth/password")
                                .header("Authorization", passwordResetToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(passwordRequest)))
                .andExpect(status().isBadRequest());

        // Cross-user password change must fail with 403
        PasswordRequest otherUserReset =
                PasswordRequest.builder()
                        .userName("otherUser")
                        .password("NewPassword123!")
                        .confirmPassword("NewPassword123!")
                        .build();
        mockMvc.perform(
                        put("/api/v1/auth/password")
                                .header("Authorization", passwordResetToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(otherUserReset)))
                .andExpect(status().isForbidden());

        mockMvc.perform(
                        delete("/api/v1/auth/deactivate/{userName}", identityRequest.userName())
                                .header("Authorization", authToken))
                .andExpect(status().isAccepted());
        PasswordRequest passwordRequestInactive =
                PasswordRequest.builder()
                        .userName(uuid)
                        .password("NewPassword123!")
                        .confirmPassword("NewPassword123!")
                        .build();
        mockMvc.perform(
                        put("/api/v1/auth/password")
                                .header("Authorization", passwordResetToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(passwordRequestInactive)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void testDeactivateUser_SuccessAndUniformDisabledLogin() throws Exception {
        mockMvc.perform(
                        delete("/api/v1/auth/deactivate/{userName}", identityRequest.userName())
                                .header("Authorization", authToken))
                .andExpect(status().isAccepted());
        mockMvc.perform(
                        post("/api/v1/auth/login")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(loginRequest)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("E0009"));
    }

    @Test
    void testUnauthenticatedProtectedAuthEndpoints_Return401Json() throws Exception {
        mockMvc.perform(get("/api/v1/auth/find/{userName}", uuid))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("E0013"));
        mockMvc.perform(
                        put("/api/v1/auth/update/{userName}", uuid)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("E0013"));
        mockMvc.perform(put("/api/v1/auth/password").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("E0013"));
        mockMvc.perform(delete("/api/v1/auth/deactivate/{userName}", uuid))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("E0013"));
    }

    @Test
    void testDeactivateUser_CrossUser_Forbidden() throws Exception {
        String otherUser = UUID.randomUUID().toString();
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
                                                        .build())))
                .andExpect(status().isOk());

        String otherToken = loginAndGetBearerToken(otherUser, "TestPassword123");

        mockMvc.perform(delete("/api/v1/auth/deactivate/{userName}", uuid).header("Authorization", otherToken))
                .andExpect(status().isForbidden());
    }

    private void seedResetToken(String userName, String jti) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        String hash = HexFormat.of().formatHex(digest.digest(jti.getBytes(StandardCharsets.UTF_8)));
        Instant now = Instant.now();
        passwordResetTokenRepository.save(
                PasswordResetTokenEntity.builder()
                        .userName(userName)
                        .tokenHash(hash)
                        .createdAt(now)
                        .expiresAt(now.plus(15, ChronoUnit.MINUTES))
                        .used(false)
                        .build());
    }

    @Test
    void testIdentityController_MalformedJsonUnsupportedMediaAndMethodNotAllowed() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{invalid-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0016"));

        mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.TEXT_PLAIN).content("plain"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.errorCode").value("E0038"));

        mockMvc.perform(get("/api/v1/auth/login").header("Authorization", authToken))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.errorCode").value("E0037"));
    }
}

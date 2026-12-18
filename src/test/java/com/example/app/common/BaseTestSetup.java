package com.example.app.common;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.app.application.service.IdentityService;
import com.example.app.security.constant.RoleType;
import com.example.app.security.model.request.IdentityRequest;
import com.example.app.security.model.request.LoginRequest;
import com.example.app.security.model.response.LoginResponse;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.ObjectMapper;

@Testcontainers
public abstract class BaseTestSetup {

    static ContainerSetup mongo = ContainerSetup.getInstance();

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.mongodb.uri", mongo::getConnectionString);
    }

    @Autowired protected MockMvc mockMvc;

    @Autowired protected ObjectMapper objectMapper;

    @Autowired protected IdentityService identityService;

    protected String authToken;
    protected String adminAuthToken;
    protected String adminUserName;
    protected String uuid;

    @BeforeEach
    void setupUserAndAuth() throws Exception {
        uuid = UUID.randomUUID().toString();
        IdentityRequest signupRequest =
                IdentityRequest.builder()
                        .userName(uuid)
                        .email(uuid + "@example.com")
                        .password("TestPassword123")
                        .role(RoleType.APP_USER)
                        .isActive(true)
                        .build();

        mockMvc.perform(
                        post("/api/v1/auth/signup")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(signupRequest)))
                .andExpect(status().isOk());

        this.authToken = loginAndGetBearerToken(uuid, "TestPassword123");

        this.adminUserName = "su_" + uuid.substring(0, 8);
        identityService.bootstrapSuperUser(
                IdentityRequest.builder()
                        .userName(adminUserName)
                        .email(adminUserName + "@example.com")
                        .password("SuperAdminPass123!")
                        .role(RoleType.SUPER_USER)
                        .isActive(true)
                        .build());
        this.adminAuthToken = loginAndGetBearerToken(adminUserName, "SuperAdminPass123!");
    }

    protected String loginAndGetBearerToken(String userName, String password) throws Exception {
        LoginRequest loginRequest = LoginRequest.builder().userName(userName).password(password).build();

        String loginResponse =
                mockMvc.perform(
                                post("/api/v1/auth/login")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(objectMapper.writeValueAsString(loginRequest)))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        LoginResponse response = objectMapper.readValue(loginResponse, LoginResponse.class);
        return "Bearer " + response.token();
    }
}

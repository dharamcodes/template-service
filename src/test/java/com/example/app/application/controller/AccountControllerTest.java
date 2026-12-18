package com.example.app.application.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.app.common.BaseTestSetup;
import com.example.app.security.constant.RoleType;
import com.example.app.security.model.request.AccountRequest;
import com.example.app.security.model.request.IdentityRequest;
import com.example.app.security.model.response.AccountResponse;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;

@SpringBootTest
@AutoConfigureMockMvc
class AccountControllerTest extends BaseTestSetup {

    private AccountRequest accountRequest;
    private String accountIdentifier;
    private String accountEmail;

    @BeforeEach
    void setUp() {
        accountIdentifier = "ACC_" + uuid.substring(0, 8);
        accountEmail = "acc_" + uuid.substring(0, 8) + "@example.com";
        accountRequest =
                AccountRequest.builder()
                        .name("Test Account")
                        .email(accountEmail)
                        .identifier(accountIdentifier)
                        .phoneNumber(1234567890L)
                        .isActive(true)
                        .build();
    }

    private AccountResponse createOwnedAccount() throws Exception {
        String responseJson =
                mockMvc.perform(
                                post("/api/v1/account")
                                        .header("Authorization", authToken)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(objectMapper.writeValueAsString(accountRequest)))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return objectMapper.readValue(responseJson, AccountResponse.class);
    }

    @Test
    void testCreateAccount_Success() throws Exception {
        AccountResponse created = createOwnedAccount();
        assertEquals(accountRequest.email(), created.email());
        assertEquals(accountRequest.name(), created.name());
        // Client-supplied identifier is ignored; server assigns high-entropy A4U Crockford Base32 ID
        assertThat(created.identifier()).isNotEqualTo(accountIdentifier).matches("^A4U[0-9A-HJKMNP-TV-Z]{16}$");
    }

    @Test
    void testCreateAccount_Exception() throws Exception {
        createOwnedAccount();

        // Unauthenticated requests return 401 JSON E0013
        mockMvc.perform(post("/api/v1/account"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("E0013"));
        mockMvc.perform(get("/api/v1/account/{identifier}", "A4UTEST0000000001"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("E0013"));
        mockMvc.perform(put("/api/v1/account/{identifier}", "A4UTEST0000000001"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("E0013"));
        mockMvc.perform(delete("/api/v1/account/{identifier}", "A4UTEST0000000001"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("E0013"));

        mockMvc.perform(
                        post("/api/v1/account")
                                .header("Authorization", authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(accountRequest)))
                .andExpect(status().isConflict());

        mockMvc.perform(
                        post("/api/v1/account")
                                .header("Authorization", authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(
                        post("/api/v1/account")
                                .header("Authorization", authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(AccountRequest.builder().build())))
                .andExpect(status().isBadRequest());
    }

    @Test
    void testGetAccount_Success() throws Exception {
        AccountResponse created = createOwnedAccount();

        mockMvc.perform(get("/api/v1/account/{identifier}", created.identifier()).header("Authorization", authToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Test Account"))
                .andExpect(jsonPath("$.identifier").value(created.identifier()))
                .andExpect(jsonPath("$.phoneNumber").value(1234567890L));
    }

    @Test
    void testGetAccount_Exception() throws Exception {
        mockMvc.perform(get("/api/v1/account/{identifier}", " ").header("Authorization", authToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid parameter."))
                .andExpect(jsonPath("$.errorCode").value("E0001"));

        mockMvc.perform(get("/api/v1/account/{identifier}", "test").header("Authorization", authToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Data not found."))
                .andExpect(jsonPath("$.errorCode").value("E0004"));
    }

    @Test
    void testUpdateAccount_Success() throws Exception {
        AccountResponse created = createOwnedAccount();
        AccountRequest updatedRequest = accountRequest.toBuilder().email("updated_" + accountEmail).build();

        mockMvc.perform(
                        put("/api/v1/account/{identifier}", created.identifier())
                                .header("Authorization", authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(updatedRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Test Account"))
                .andExpect(jsonPath("$.identifier").value(created.identifier()))
                .andExpect(jsonPath("$.email").value("updated_" + accountEmail))
                .andExpect(jsonPath("$.phoneNumber").value(1234567890L));
    }

    @Test
    void testUpdateAccount_Exception() throws Exception {
        mockMvc.perform(
                        put("/api/v1/account/{identifier}", " ")
                                .header("Authorization", authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(accountRequest)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid parameter."))
                .andExpect(jsonPath("$.errorCode").value("E0001"));

        mockMvc.perform(
                        put("/api/v1/account/{identifier}", "A4UMISSINGACCOUNT1")
                                .header("Authorization", authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(accountRequest)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Data not found."))
                .andExpect(jsonPath("$.errorCode").value("E0004"));
    }

    @Test
    void testDeactivateAccount_Success() throws Exception {
        AccountResponse created = createOwnedAccount();

        mockMvc.perform(delete("/api/v1/account/{identifier}", created.identifier()).header("Authorization", authToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/account/{identifier}", created.identifier()).header("Authorization", authToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Test Account"))
                .andExpect(jsonPath("$.identifier").value(created.identifier()))
                .andExpect(jsonPath("$.phoneNumber").value(1234567890L))
                .andExpect(jsonPath("$.isActive").value(false));
    }

    @Test
    void testDeactivateAccount_Exception() throws Exception {
        mockMvc.perform(delete("/api/v1/account/{identifier}", " ").header("Authorization", authToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0001"));

        mockMvc.perform(delete("/api/v1/account/{identifier}", "A4UMISSINGACCOUNT1").header("Authorization", authToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("E0004"));
    }

    @Test
    void testCrossUserAccountAccess_UniformNotFound() throws Exception {
        AccountResponse created = createOwnedAccount();
        String otherUser = UUID.randomUUID().toString();
        IdentityRequest otherSignup =
                IdentityRequest.builder()
                        .userName(otherUser)
                        .email(otherUser + "@example.com")
                        .password("TestPassword123")
                        .role(RoleType.APP_USER)
                        .isActive(true)
                        .build();
        mockMvc.perform(
                        post("/api/v1/auth/signup")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(otherSignup)))
                .andExpect(status().isOk());

        String otherToken = loginAndGetBearerToken(otherUser, "TestPassword123");

        // Anti-oracle uniform 404 DATA_NOT_FOUND across GET, PUT, DELETE for unowned accounts
        mockMvc.perform(get("/api/v1/account/{identifier}", created.identifier()).header("Authorization", otherToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("E0004"));
        mockMvc.perform(
                        put("/api/v1/account/{identifier}", created.identifier())
                                .header("Authorization", otherToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(accountRequest)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("E0004"));
        mockMvc.perform(
                        delete("/api/v1/account/{identifier}", created.identifier())
                                .header("Authorization", otherToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("E0004"));
    }

    @Test
    void testAccountController_MalformedJsonUnsupportedMediaAndMethodNotAllowed() throws Exception {
        mockMvc.perform(
                        post("/api/v1/account")
                                .header("Authorization", authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{malformed"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0016"))
                .andExpect(jsonPath("$.message").value("Invalid JSON format."));

        mockMvc.perform(
                        post("/api/v1/account")
                                .header("Authorization", authToken)
                                .contentType(MediaType.TEXT_PLAIN)
                                .content("plain text"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.errorCode").value("E0038"))
                .andExpect(jsonPath("$.message").value("Unsupported media type."));

        mockMvc.perform(
                        patch("/api/v1/account")
                                .header("Authorization", authToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.errorCode").value("E0037"))
                .andExpect(jsonPath("$.message").value("HTTP method not allowed."));
    }
}

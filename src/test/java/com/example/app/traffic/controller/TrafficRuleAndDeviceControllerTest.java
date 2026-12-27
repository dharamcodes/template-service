package com.example.app.traffic.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.app.common.BaseTestSetup;
import com.example.app.security.constant.RoleType;
import com.example.app.security.model.request.IdentityRequest;
import com.example.app.traffic.constant.DeviceStatus;
import com.example.app.traffic.constant.DeviceType;
import com.example.app.traffic.constant.RuleType;
import com.example.app.traffic.model.cache.DeviceRuleSnapshot;
import com.example.app.traffic.model.cache.RuleSnapshot;
import com.example.app.traffic.model.request.DeviceRequest;
import com.example.app.traffic.model.request.DeviceRuleBindRequest;
import com.example.app.traffic.model.request.RuleRequest;
import com.example.app.traffic.model.request.TenantMembershipRequest;
import com.example.app.traffic.security.TenantAccessGuard;
import com.example.app.traffic.service.DeviceRuleCacheService;
import java.math.BigDecimal;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestConstructor;

@SpringBootTest
@AutoConfigureMockMvc
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class TrafficRuleAndDeviceControllerTest extends BaseTestSetup {

    private static final String RULES_PATH = "/api/v1/traffic/rules";
    private static final String DEVICES_PATH = "/api/v1/traffic/devices";
    private static final String MEMBERSHIPS_PATH = "/api/v1/traffic/memberships";
    private static final String USER_CREDENTIAL = "ManagerAuth123!";

    private final DeviceRuleCacheService deviceRuleCacheService;

    TrafficRuleAndDeviceControllerTest(DeviceRuleCacheService deviceRuleCacheService) {
        this.deviceRuleCacheService = deviceRuleCacheService;
    }

    private String tenantAlpha;
    private String tenantBeta;
    private String managerToken;
    private String betaManagerToken;

    @BeforeEach
    void setUpTenantsAndManagers() throws Exception {
        String suffix = uuid.substring(0, 8);
        tenantAlpha = "t-alpha-" + suffix;
        tenantBeta = "t-beta-" + suffix;

        String alphaManager = "mgr_a_" + suffix;
        managerToken = createRoleUserAndAddMembership(alphaManager, RoleType.APP_MANAGER, tenantAlpha);

        String betaManager = "mgr_b_" + suffix;
        betaManagerToken = createRoleUserAndAddMembership(betaManager, RoleType.APP_MANAGER, tenantBeta);

        // Add base APP_USER (uuid / authToken) as a read-only member of tenantAlpha
        mockMvc.perform(
                        post(MEMBERSHIPS_PATH)
                                .header("Authorization", adminAuthToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new TenantMembershipRequest(uuid))))
                .andExpect(status().isOk());
    }

    @Test
    void reusableMtoNRulesAndDevices_SharedRuleEditEvictsAllBoundDevices_AndRbacEnforced() throws Exception {
        // Create 2 reusable rules in tenantAlpha (normalized to uppercase)
        RuleRequest speedRule =
                new RuleRequest(
                        "speed-school-40",
                        "School Zone 40",
                        RuleType.SPEED_LIMIT,
                        40,
                        null,
                        null,
                        new BigDecimal("150.00"),
                        "usd",
                        true);
        RuleRequest redLightRule =
                new RuleRequest(
                        "red-main-500",
                        "Main St Red Light",
                        RuleType.RED_LIGHT,
                        null,
                        null,
                        500,
                        new BigDecimal("225.50"),
                        "USD",
                        null);

        mockMvc.perform(
                        post(RULES_PATH)
                                .header("Authorization", managerToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(speedRule)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ruleCode").value("SPEED-SCHOOL-40"))
                .andExpect(jsonPath("$.graceKmh").value(0))
                .andExpect(jsonPath("$.currency").value("USD"))
                .andExpect(jsonPath("$.active").value(true));

        mockMvc.perform(
                        post(RULES_PATH)
                                .header("Authorization", managerToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(redLightRule)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ruleCode").value("RED-MAIN-500"))
                .andExpect(jsonPath("$.active").value(true));

        // Duplicate ruleCode in same tenant -> 409 E0006
        mockMvc.perform(
                        post(RULES_PATH)
                                .header("Authorization", managerToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(speedRule)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("E0006"));

        // Register 2 devices sharing SPEED-SCHOOL-40 (M:N reuse across >= 2 devices)
        DeviceRequest cam1 =
                new DeviceRequest(
                        "cam-north-01",
                        DeviceType.MULTI_SENSOR,
                        "North School Crossing",
                        null,
                        Set.of("speed-school-40", "red-main-500"));
        DeviceRequest cam2 =
                new DeviceRequest(
                        "cam-south-02",
                        DeviceType.SPEED_CAMERA,
                        "South School Crossing",
                        DeviceStatus.ACTIVE,
                        Set.of("SPEED-SCHOOL-40"));

        mockMvc.perform(
                        post(DEVICES_PATH)
                                .header("Authorization", managerToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(cam1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deviceCode").value("CAM-NORTH-01"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.boundRuleCodes[0]").value("RED-MAIN-500"))
                .andExpect(jsonPath("$.boundRuleCodes[1]").value("SPEED-SCHOOL-40"));

        mockMvc.perform(
                        post(DEVICES_PATH)
                                .header("Authorization", managerToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(cam2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deviceCode").value("CAM-SOUTH-02"))
                .andExpect(jsonPath("$.boundRuleCodes[0]").value("SPEED-SCHOOL-40"));

        // Duplicate deviceCode -> 409 E0006
        mockMvc.perform(
                        post(DEVICES_PATH)
                                .header("Authorization", managerToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(cam2)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("E0006"));

        // Warm Caffeine cache for both CAM-NORTH-01 and CAM-SOUTH-02
        DeviceRuleSnapshot snap1Before = deviceRuleCacheService.getSnapshot(tenantAlpha, "CAM-NORTH-01");
        DeviceRuleSnapshot snap2Before = deviceRuleCacheService.getSnapshot(tenantAlpha, "CAM-SOUTH-02");
        assertThat(snap1Before.activeRules()).hasSize(2);
        assertThat(snap2Before.activeRules()).extracting(RuleSnapshot::maxSpeedKmh).containsExactly(40);

        // Edit shared rule SPEED-SCHOOL-40 (maxSpeedKmh 40 -> 30): must evict BOTH bound devices!
        RuleRequest updatedSpeed =
                new RuleRequest(
                        "SPEED-SCHOOL-40",
                        "School Zone 30 Strict",
                        RuleType.SPEED_LIMIT,
                        30,
                        3,
                        null,
                        new BigDecimal("180.00"),
                        "USD",
                        true);
        mockMvc.perform(
                        put(RULES_PATH + "/{ruleCode}", "speed-school-40")
                                .header("Authorization", managerToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(updatedSpeed)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maxSpeedKmh").value(30))
                .andExpect(jsonPath("$.graceKmh").value(3));

        assertThat(deviceRuleCacheService.getSnapshot(tenantAlpha, "CAM-NORTH-01").activeRules())
                .filteredOn(r -> "SPEED-SCHOOL-40".equals(r.ruleCode()))
                .extracting(RuleSnapshot::maxSpeedKmh)
                .containsExactly(30);
        assertThat(deviceRuleCacheService.getSnapshot(tenantAlpha, "CAM-SOUTH-02").activeRules())
                .extracting(RuleSnapshot::maxSpeedKmh)
                .containsExactly(30);

        // APP_USER can read rules & devices (GET), but cannot mutate (POST/PUT -> 403 E0005)
        mockMvc.perform(
                        get(RULES_PATH + "/{ruleCode}", "SPEED-SCHOOL-40")
                                .header("Authorization", authToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maxSpeedKmh").value(30));

        mockMvc.perform(
                        get(RULES_PATH)
                                .header("Authorization", authToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .param("active", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        mockMvc.perform(
                        get(RULES_PATH)
                                .header("Authorization", authToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        mockMvc.perform(
                        get(DEVICES_PATH + "/{deviceCode}", "CAM-NORTH-01")
                                .header("Authorization", authToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.boundRuleCodes.length()").value(2));

        mockMvc.perform(
                        get(DEVICES_PATH)
                                .header("Authorization", authToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        mockMvc.perform(
                        post(RULES_PATH)
                                .header("Authorization", authToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(speedRule)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("E0005"));

        // Update device metadata/status (preserving existing bindings when boundRuleCodes is null) and evict cache
        DeviceRequest deactivateCam2 =
                new DeviceRequest(
                        "CAM-SOUTH-02",
                        DeviceType.SPEED_CAMERA,
                        "South School Crossing Renovated",
                        DeviceStatus.INACTIVE,
                        null);
        mockMvc.perform(
                        put(DEVICES_PATH + "/{deviceCode}", "CAM-SOUTH-02")
                                .header("Authorization", managerToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(deactivateCam2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"))
                .andExpect(jsonPath("$.boundRuleCodes[0]").value("SPEED-SCHOOL-40"));

        assertThat(deviceRuleCacheService.getSnapshot(tenantAlpha, "CAM-SOUTH-02").status())
                .isEqualTo(DeviceStatus.INACTIVE);

        // Replace bindings via PUT /{deviceCode}/rules with empty set -> unbinds cleanly
        mockMvc.perform(
                        put(DEVICES_PATH + "/{deviceCode}/rules", "CAM-SOUTH-02")
                                .header("Authorization", managerToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new DeviceRuleBindRequest(Set.of()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.boundRuleCodes").isEmpty());
        assertThat(deviceRuleCacheService.getSnapshot(tenantAlpha, "CAM-SOUTH-02").activeRules()).isEmpty();
    }

    @Test
    void validationBva_ThresholdMismatch_MixedCurrency_CrossTenantBind_AndOver32Rules() throws Exception {
        // SPEED_LIMIT missing maxSpeedKmh -> 400 E0001
        RuleRequest speedMissingMax =
                new RuleRequest(
                        "BAD-SPEED",
                        "Missing Max",
                        RuleType.SPEED_LIMIT,
                        null,
                        5,
                        null,
                        new BigDecimal("100.00"),
                        "USD",
                        true);
        mockMvc.perform(
                        post(RULES_PATH)
                                .header("Authorization", managerToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(speedMissingMax)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0001"));

        // RED_LIGHT missing minRedDurationMillis -> 400 E0001
        RuleRequest redMissingMin =
                new RuleRequest(
                        "BAD-RED",
                        "Missing Min Red",
                        RuleType.RED_LIGHT,
                        null,
                        null,
                        null,
                        new BigDecimal("100.00"),
                        "USD",
                        true);
        mockMvc.perform(
                        post(RULES_PATH)
                                .header("Authorization", managerToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(redMissingMin)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0001"));

        // Seed USD rule & EUR rule in tenantAlpha, plus a rule in tenantBeta
        createRule(tenantAlpha, managerToken, "USD-RULE-1", "USD", 50);
        createRule(tenantAlpha, managerToken, "EUR-RULE-1", "EUR", 60);
        createRule(tenantBeta, betaManagerToken, "BETA-ONLY-RULE", "USD", 70);

        // Register a device in tenantAlpha
        DeviceRequest dev =
                new DeviceRequest("DEV-BVA-01", DeviceType.RADAR_SENSOR, "Highway Mile 4", DeviceStatus.ACTIVE, null);
        mockMvc.perform(
                        post(DEVICES_PATH)
                                .header("Authorization", managerToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(dev)))
                .andExpect(status().isOk());

        // Mixed currency bind (USD + EUR) -> 400 E0001
        mockMvc.perform(
                        put(DEVICES_PATH + "/{deviceCode}/rules", "DEV-BVA-01")
                                .header("Authorization", managerToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(
                                                new DeviceRuleBindRequest(Set.of("USD-RULE-1", "EUR-RULE-1")))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0001"));

        // Cross-tenant / unknown rule bind -> 404 E0004
        mockMvc.perform(
                        put(DEVICES_PATH + "/{deviceCode}/rules", "DEV-BVA-01")
                                .header("Authorization", managerToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(
                                                new DeviceRuleBindRequest(Set.of("BETA-ONLY-RULE")))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("E0004"));

        // > 32 bound rule codes -> 400 E0039 (@Size(max = 32))
        Set<String> thirtyThreeCodes =
                IntStream.rangeClosed(1, 33)
                        .mapToObj(i -> "RULE-CODE-" + i)
                        .collect(Collectors.toCollection(LinkedHashSet::new));
        mockMvc.perform(
                        put(DEVICES_PATH + "/{deviceCode}/rules", "DEV-BVA-01")
                                .header("Authorization", managerToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new DeviceRuleBindRequest(thirtyThreeCodes))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0039"));

        // Currency change on an already-bound rule that would create mixed currencies on a bound device -> 400 E0001
        createRule(tenantAlpha, managerToken, "USD-RULE-2", "USD", 80);
        mockMvc.perform(
                        put(DEVICES_PATH + "/{deviceCode}/rules", "DEV-BVA-01")
                                .header("Authorization", managerToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(
                                                new DeviceRuleBindRequest(Set.of("USD-RULE-1", "USD-RULE-2")))))
                .andExpect(status().isOk());

        RuleRequest flipToEur =
                new RuleRequest(
                        "USD-RULE-1",
                        "Flipped Currency",
                        RuleType.SPEED_LIMIT,
                        50,
                        5,
                        null,
                        new BigDecimal("100.00"),
                        "EUR",
                        true);
        mockMvc.perform(
                        put(RULES_PATH + "/{ruleCode}", "USD-RULE-1")
                                .header("Authorization", managerToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(flipToEur)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0001"));

        // Path code mismatch on PUT rule & PUT device -> 400 E0001; missing rule/device -> 404 E0004
        mockMvc.perform(
                        put(RULES_PATH + "/{ruleCode}", "OTHER-CODE")
                                .header("Authorization", managerToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(flipToEur)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0001"));

        mockMvc.perform(
                        put(DEVICES_PATH + "/{deviceCode}", "OTHER-DEV")
                                .header("Authorization", managerToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(dev)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0001"));

        mockMvc.perform(
                        get(RULES_PATH + "/{ruleCode}", "NO-SUCH-RULE")
                                .header("Authorization", authToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("E0004"));

        mockMvc.perform(
                        get(DEVICES_PATH + "/{deviceCode}", "NO-SUCH-DEV")
                                .header("Authorization", authToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("E0004"));
    }

    private void createRule(String tenantId, String token, String code, String currency, int maxSpeed)
            throws Exception {
        RuleRequest req =
                new RuleRequest(
                        code,
                        "Rule " + code,
                        RuleType.SPEED_LIMIT,
                        maxSpeed,
                        5,
                        null,
                        new BigDecimal("100.00"),
                        currency,
                        true);
        mockMvc.perform(
                        post(RULES_PATH)
                                .header("Authorization", token)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantId)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk());
    }

    private String createRoleUserAndAddMembership(String username, RoleType role, String tenantId) throws Exception {
        IdentityRequest signup =
                IdentityRequest.builder()
                        .userName(username)
                        .email(username + "@example.com")
                        .password(USER_CREDENTIAL)
                        .role(role)
                        .isActive(true)
                        .build();
        mockMvc.perform(
                        post("/api/v1/auth/signup")
                                .header("Authorization", adminAuthToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(signup)))
                .andExpect(status().isOk());

        mockMvc.perform(
                        post(MEMBERSHIPS_PATH)
                                .header("Authorization", adminAuthToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantId)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new TenantMembershipRequest(username))))
                .andExpect(status().isOk());

        return loginAndGetBearerToken(username, USER_CREDENTIAL);
    }
}

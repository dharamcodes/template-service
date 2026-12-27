package com.example.app.traffic.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.example.app.common.BaseTestSetup;
import com.example.app.security.constant.RoleType;
import com.example.app.security.model.request.IdentityRequest;
import com.example.app.traffic.constant.DeviceStatus;
import com.example.app.traffic.constant.DeviceType;
import com.example.app.traffic.constant.RuleType;
import com.example.app.traffic.constant.SignalPhase;
import com.example.app.traffic.model.request.DeviceRequest;
import com.example.app.traffic.model.request.RuleRequest;
import com.example.app.traffic.model.request.TenantMembershipRequest;
import com.example.app.traffic.model.request.ViolationEventRequest;
import com.example.app.traffic.model.response.ViolationEvaluationResponse;
import com.example.app.traffic.notification.LoggingNotificationService;
import com.example.app.traffic.repository.TrafficTicketRepository;
import com.example.app.traffic.security.TenantAccessGuard;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestConstructor;

@SpringBootTest
@AutoConfigureMockMvc
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class TrafficTicketControllerConcurrencyTest extends BaseTestSetup {

    private static final String MEMBERSHIPS_PATH = "/api/v1/traffic/memberships";
    private static final String RULES_PATH = "/api/v1/traffic/rules";
    private static final String DEVICES_PATH = "/api/v1/traffic/devices";
    private static final String VIOLATIONS_PATH = "/api/v1/traffic/violations";
    private static final String TICKETS_PATH = "/api/v1/traffic/tickets";
    private static final String USER_CREDENTIAL = "TicketFlow123!";

    private final TrafficTicketRepository trafficTicketRepository;

    TrafficTicketControllerConcurrencyTest(TrafficTicketRepository trafficTicketRepository) {
        this.trafficTicketRepository = trafficTicketRepository;
    }

    private String tenantAlpha;
    private String tenantBeta;
    private String alphaManagerToken;
    private String betaUserToken;

    @BeforeEach
    void setUpTenantsRulesAndDevices() throws Exception {
        String suffix = uuid.substring(0, 8);
        tenantAlpha = "tkt-alpha-" + suffix;
        tenantBeta = "tkt-beta-" + suffix;

        alphaManagerToken = createRoleUserAndAddMembership("tmgr_" + suffix, RoleType.APP_MANAGER, tenantAlpha);
        betaUserToken = createRoleUserAndAddMembership("tusr_b_" + suffix, RoleType.APP_USER, tenantBeta);

        // Add default APP_USER (uuid / authToken) to tenantAlpha
        mockMvc.perform(
                        post(MEMBERSHIPS_PATH)
                                .header("Authorization", adminAuthToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new TenantMembershipRequest(uuid))))
                .andExpect(status().isOk());

        // Seed reusable SPEED_LIMIT (50 + 5 grace = 55) and RED_LIGHT (500 ms) rules in tenantAlpha
        RuleRequest speed50 =
                new RuleRequest(
                        "SPEED-50",
                        "Arterial 50",
                        RuleType.SPEED_LIMIT,
                        50,
                        5,
                        null,
                        new BigDecimal("150.00"),
                        "USD",
                        true);
        RuleRequest red500 =
                new RuleRequest(
                        "RED-500",
                        "Signal 500ms",
                        RuleType.RED_LIGHT,
                        null,
                        null,
                        500,
                        new BigDecimal("225.50"),
                        "USD",
                        true);
        mockMvc.perform(
                        post(RULES_PATH)
                                .header("Authorization", alphaManagerToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(speed50)))
                .andExpect(status().isOk());
        mockMvc.perform(
                        post(RULES_PATH)
                                .header("Authorization", alphaManagerToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(red500)))
                .andExpect(status().isOk());

        // Register ACTIVE multi-sensor CAM-01 and INACTIVE sensor CAM-OFF
        DeviceRequest activeCam =
                new DeviceRequest(
                        "CAM-01",
                        DeviceType.MULTI_SENSOR,
                        " Broadway & 42nd ",
                        DeviceStatus.ACTIVE,
                        Set.of("SPEED-50", "RED-500"));
        DeviceRequest inactiveCam =
                new DeviceRequest(
                        "CAM-OFF",
                        DeviceType.SPEED_CAMERA,
                        "Maintenance Depot",
                        DeviceStatus.INACTIVE,
                        Set.of("SPEED-50"));
        mockMvc.perform(
                        post(DEVICES_PATH)
                                .header("Authorization", alphaManagerToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(activeCam)))
                .andExpect(status().isOk());
        mockMvc.perform(
                        post(DEVICES_PATH)
                                .header("Authorization", alphaManagerToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(inactiveCam)))
                .andExpect(status().isOk());
    }

    @Test
    void ingestAndQueryLifecycle_CleanTelemetry_InactiveDevice_MultiRuleFineSum_AndCrossTenantIsolation()
            throws Exception {
        // Missing device -> 404 E0004
        ViolationEventRequest unknownDevice =
                new ViolationEventRequest(
                        "evt-missing", "CAM-UNKNOWN", "NY-1001", Instant.parse("2026-12-26T10:00:00Z"), 80, null, null);
        mockMvc.perform(
                        post(VIOLATIONS_PATH)
                                .header("Authorization", authToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(unknownDevice)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("E0004"));

        // INACTIVE device -> 403 E0034 OPERATION_NOT_ALLOWED
        ViolationEventRequest inactiveEvent =
                new ViolationEventRequest(
                        "evt-inactive", "CAM-OFF", "NY-1002", Instant.parse("2026-12-26T10:01:00Z"), 90, null, null);
        mockMvc.perform(
                        post(VIOLATIONS_PATH)
                                .header("Authorization", authToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(inactiveEvent)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("E0034"));

        // Clean telemetry at exact threshold (55 km/h, GREEN) -> ticketIssued=false, 0 tickets, 0 notifications
        ViolationEventRequest cleanEvent =
                new ViolationEventRequest(
                        "evt-clean-1",
                        "CAM-01",
                        "NY-1003",
                        Instant.parse("2026-12-26T10:02:00Z"),
                        55,
                        SignalPhase.GREEN,
                        0);
        mockMvc.perform(
                        post(VIOLATIONS_PATH)
                                .header("Authorization", authToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(cleanEvent)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticketIssued").value(false))
                .andExpect(jsonPath("$.ticket").isEmpty());

        // Compound violation triggering BOTH RED-500 and SPEED-50 -> totalFineAmount = 375.50
        ViolationEventRequest dualViolation =
                new ViolationEventRequest(
                        "evt-dual-1",
                        "cam-01",
                        "ny-7742",
                        Instant.parse("2026-12-26T10:05:00Z"),
                        68,
                        SignalPhase.RED,
                        650);
        String evalJson =
                mockMvc.perform(
                                post(VIOLATIONS_PATH)
                                        .header("Authorization", authToken)
                                        .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(objectMapper.writeValueAsString(dualViolation)))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.ticketIssued").value(true))
                        .andExpect(jsonPath("$.ticket.licensePlate").value("NY-7742"))
                        .andExpect(jsonPath("$.ticket.totalFineAmount").value(375.50))
                        .andExpect(jsonPath("$.ticket.currency").value("USD"))
                        .andExpect(jsonPath("$.ticket.violations.length()").value(2))
                        .andExpect(jsonPath("$.ticket.violations[0].ruleCode").value("RED-500"))
                        .andExpect(jsonPath("$.ticket.violations[1].ruleCode").value("SPEED-50"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        ViolationEvaluationResponse issued = objectMapper.readValue(evalJson, ViolationEvaluationResponse.class);
        String ticketId = issued.ticket().ticketId();

        // GET ticket by ID in same tenant -> 200 OK
        mockMvc.perform(
                        get(TICKETS_PATH + "/{ticketId}", ticketId)
                                .header("Authorization", authToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticketId").value(ticketId));

        // Cross-tenant GET ticket by ID from tenantBeta member -> 404 E0004 (anti-oracle tenant isolation)
        mockMvc.perform(
                        get(TICKETS_PATH + "/{ticketId}", ticketId)
                                .header("Authorization", betaUserToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantBeta))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("E0004"));

        // Blank ticketId -> 400 E0001
        mockMvc.perform(
                        get(TICKETS_PATH + "/{ticketId}", "   ")
                                .header("Authorization", authToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0001"));

        // List tickets unfiltered & filtered by deviceCode + invalid pagination type 400 E0001
        mockMvc.perform(
                        get(TICKETS_PATH)
                                .header("Authorization", authToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(
                        get(TICKETS_PATH)
                                .header("Authorization", authToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .param("deviceCode", "cam-01")
                                .param("page", "-1")
                                .param("size", "200"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(100))
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(
                        get(TICKETS_PATH)
                                .header("Authorization", authToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .param("page", "not-an-int"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("E0001"));
    }

    @Test
    void sixteenThreadDuplicateEventBurst_IssuesSingleTicketAndSingleNotification() throws Exception {
        Logger notifyLogger = (Logger) LoggerFactory.getLogger(LoggingNotificationService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        notifyLogger.addAppender(appender);

        String duplicateEventId = "evt-burst-" + uuid.substring(0, 8);
        ViolationEventRequest payload =
                new ViolationEventRequest(
                        duplicateEventId,
                        "CAM-01",
                        "TX-9042",
                        Instant.parse("2026-12-26T11:00:00Z"),
                        82,
                        SignalPhase.GREEN,
                        0);
        String body = objectMapper.writeValueAsString(payload);

        int threads = 16;
        CyclicBarrier barrier = new CyclicBarrier(threads);
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            List<Callable<Integer>> tasks =
                    IntStream.range(0, threads)
                            .<Callable<Integer>>mapToObj(_ ->
                                    () -> {
                                        barrier.await(10, TimeUnit.SECONDS);
                                        return mockMvc.perform(
                                                        post(VIOLATIONS_PATH)
                                                                .header("Authorization", authToken)
                                                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                                                .contentType(MediaType.APPLICATION_JSON)
                                                                .content(body))
                                                .andReturn()
                                                .getResponse()
                                                .getStatus();
                                    })
                            .toList();

            List<Future<Integer>> futures = pool.invokeAll(tasks);
            List<Integer> statuses =
                    futures.stream()
                            .map(f -> {
                                try {
                                    return f.get(10, TimeUnit.SECONDS);
                                } catch (Exception e) {
                                    throw new RuntimeException(e);
                                }
                            })
                            .toList();

            assertThat(statuses.stream().filter(s -> s == 200).count()).isEqualTo(1L);
            assertThat(statuses.stream().filter(s -> s == 409).count()).isEqualTo(15L);
            assertThat(
                            trafficTicketRepository.countByTenantIdAndDeviceCodeAndEventId(
                                    tenantAlpha, "CAM-01", duplicateEventId))
                    .isEqualTo(1L);
            assertThat(appender.list).hasSize(1);
            assertThat(appender.list.getFirst().getFormattedMessage()).contains("plate='*****42'");
        } finally {
            notifyLogger.detachAppender(appender);
        }
    }

    @Test
    void concurrentIngestionDuringLiveSharedRuleUpdate_ZeroErrorsAndImmediateEvictionVisibility() throws Exception {
        int workers = 8;
        CyclicBarrier barrier = new CyclicBarrier(workers + 1);
        try (ExecutorService pool = Executors.newFixedThreadPool(workers + 1)) {
            List<Callable<Integer>> tasks = new java.util.ArrayList<>();
            for (int i = 0; i < workers; i++) {
                final int idx = i;
                tasks.add(() -> {
                    barrier.await(10, TimeUnit.SECONDS);
                    ViolationEventRequest event =
                            new ViolationEventRequest(
                                    "evt-race-" + idx,
                                    "CAM-01",
                                    "CA-33" + idx,
                                    Instant.parse("2026-12-26T11:30:00Z"),
                                    48,
                                    SignalPhase.GREEN,
                                    0);
                    return mockMvc.perform(
                                    post(VIOLATIONS_PATH)
                                            .header("Authorization", authToken)
                                            .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                            .contentType(MediaType.APPLICATION_JSON)
                                            .content(objectMapper.writeValueAsString(event)))
                            .andReturn()
                            .getResponse()
                            .getStatus();
                });
            }
            tasks.add(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                RuleRequest tightenTo40 =
                        new RuleRequest(
                                "SPEED-50",
                                "Tightened to 40",
                                RuleType.SPEED_LIMIT,
                                40,
                                2,
                                null,
                                new BigDecimal("190.00"),
                                "USD",
                                true);
                return mockMvc.perform(
                                put(RULES_PATH + "/{ruleCode}", "SPEED-50")
                                        .header("Authorization", alphaManagerToken)
                                        .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(objectMapper.writeValueAsString(tightenTo40)))
                        .andReturn()
                        .getResponse()
                        .getStatus();
            });

            for (Future<Integer> future : pool.invokeAll(tasks)) {
                assertThat(future.get(10, TimeUnit.SECONDS)).isEqualTo(200);
            }
        }

        // Subsequent 48 km/h event deterministically sees tightened 40 + 2 = 42 km/h threshold -> ticketIssued=true
        ViolationEventRequest postUpdateEvent =
                new ViolationEventRequest(
                        "evt-after-tighten",
                        "CAM-01",
                        "CA-8899",
                        Instant.parse("2026-12-26T11:35:00Z"),
                        48,
                        SignalPhase.GREEN,
                        0);
        mockMvc.perform(
                        post(VIOLATIONS_PATH)
                                .header("Authorization", authToken)
                                .header(TenantAccessGuard.TENANT_HEADER, tenantAlpha)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(postUpdateEvent)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticketIssued").value(true))
                .andExpect(jsonPath("$.ticket.totalFineAmount").value(190.00));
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

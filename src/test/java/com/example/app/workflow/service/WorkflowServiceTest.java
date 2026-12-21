package com.example.app.workflow.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.app.exception.AppException;
import com.example.app.exception.constant.ErrorType;
import com.example.app.workflow.domain.WorkflowSnapshot;
import com.example.app.workflow.domain.WorkflowState;
import com.example.app.workflow.domain.WorkflowStateEvaluator;
import com.example.app.workflow.domain.WorkflowSubstate;
import com.example.app.workflow.mapper.WorkflowMapper;
import com.example.app.workflow.model.entity.WorkflowEntity;
import com.example.app.workflow.model.request.CreateWorkflowRequest;
import com.example.app.workflow.model.request.UpdateWorkflowRequest;
import com.example.app.workflow.model.response.WorkflowPageResponse;
import com.example.app.workflow.model.response.WorkflowResponse;
import com.example.app.workflow.repository.WorkflowRepository;
import com.example.app.workflow.service.impl.WorkflowServiceImpl;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

class WorkflowServiceTest {

    private static final Instant START = Instant.parse("2026-12-21T10:00:00.000Z");
    private static final Instant MIDPOINT = Instant.parse("2026-12-21T10:05:00.000Z");
    private static final Instant END = Instant.parse("2026-12-21T10:10:00.000Z");

    private WorkflowRepository workflowRepository;
    private WorkflowSnapshotStore workflowSnapshotStore;
    private MongoTemplate mongoTemplate;
    private MutableClock clock;
    private WorkflowServiceImpl service;

    @BeforeEach
    void setUp() {
        workflowRepository = mock(WorkflowRepository.class);
        workflowSnapshotStore = mock(WorkflowSnapshotStore.class);
        mongoTemplate = mock(MongoTemplate.class);
        clock = new MutableClock(START.minusSeconds(60));
        WorkflowStateEvaluator evaluator = new WorkflowStateEvaluator();
        WorkflowMapper mapper = Mappers.getMapper(WorkflowMapper.class);
        service =
                new WorkflowServiceImpl(
                        workflowRepository,
                        workflowSnapshotStore,
                        evaluator,
                        mapper,
                        mongoTemplate,
                        clock,
                        new SimpleMeterRegistry());
        authenticateAs("alice", "ROLE_APP_USER");
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("createWorkflow normalizes name/description, accepts 2s window, and rejects <2s or blank name")
    void shouldCreateWorkflowWithNormalizationAndWindowValidation() {
        when(workflowRepository.save(any(WorkflowEntity.class)))
                .thenAnswer(inv -> {
                    WorkflowEntity saved = inv.getArgument(0);
                    saved.setIdentifier("W4U0000000000000001");
                    return saved;
                });

        CreateWorkflowRequest req =
                new CreateWorkflowRequest("  Nightly Build  ", "  Runs CI  ", START, START.plusMillis(2000));
        WorkflowResponse res = service.createWorkflow(req, "alice");

        assertThat(res.identifier()).isEqualTo("W4U0000000000000001");
        assertThat(res.ownerUsername()).isEqualTo("alice");
        assertThat(res.name()).isEqualTo("Nightly Build");
        assertThat(res.description()).isEqualTo("Runs CI");
        assertThat(res.state()).isEqualTo(WorkflowState.SCHEDULED);
        assertThat(res.substate()).isNull();
        assertThat(res.midpoint()).isEqualTo(START.plusMillis(1000));
        assertThat(res.isActive()).isTrue();

        ArgumentCaptor<WorkflowEntity> captor = ArgumentCaptor.forClass(WorkflowEntity.class);
        verify(workflowRepository).save(captor.capture());
        assertThat(captor.getValue().getNormalizedName()).isEqualTo("nightly build");

        CreateWorkflowRequest nullDescReq = new CreateWorkflowRequest("Minimal", null, START, END);
        assertThat(service.createWorkflow(nullDescReq, "alice").description()).isNull();

        assertThatThrownBy(() ->
                        service.createWorkflow(
                                new CreateWorkflowRequest("Short", null, START, START.plusMillis(1999)), "alice"))
                .isInstanceOf(AppException.class)
                .extracting("errorType")
                .isEqualTo(ErrorType.VALIDATION_FAILED);

        assertThatThrownBy(() -> service.createWorkflow(new CreateWorkflowRequest("   ", null, START, END), "alice"))
                .isInstanceOf(AppException.class)
                .extracting("errorType")
                .isEqualTo(ErrorType.VALIDATION_FAILED);
    }

    @Test
    @DisplayName("getWorkflow serves live derived state from cached snapshot as injectable Clock advances")
    void shouldDeriveFreshStateFromCachedSnapshotAcrossTimeBoundaries() {
        WorkflowSnapshot snapshot =
                new WorkflowSnapshot(
                        "WF-1", "alice", "Flow", "Desc", START, END, null, null, true, START, START, "alice", "alice");
        when(workflowSnapshotStore.findActiveSnapshot("WF-1")).thenReturn(snapshot);

        clock.setInstant(START.minusMillis(1));
        assertThat(service.getWorkflow("WF-1").state()).isEqualTo(WorkflowState.SCHEDULED);

        clock.setInstant(START);
        WorkflowResponse startedFirst = service.getWorkflow("WF-1");
        assertThat(startedFirst.state()).isEqualTo(WorkflowState.STARTED);
        assertThat(startedFirst.substate()).isEqualTo(WorkflowSubstate.FIRST_HALF);

        clock.setInstant(MIDPOINT);
        WorkflowResponse startedSecond = service.getWorkflow("WF-1");
        assertThat(startedSecond.state()).isEqualTo(WorkflowState.STARTED);
        assertThat(startedSecond.substate()).isEqualTo(WorkflowSubstate.SECOND_HALF);

        clock.setInstant(END);
        WorkflowResponse ended = service.getWorkflow("WF-1");
        assertThat(ended.state()).isEqualTo(WorkflowState.ENDED);
        assertThat(ended.substate()).isNull();
    }

    @Test
    @DisplayName("getWorkflow enforces identifier validation, 404, BOLA 403, and admin override")
    void shouldEnforceGetWorkflowGuardsAndBola() {
        assertThatThrownBy(() -> service.getWorkflow("   "))
                .isInstanceOf(AppException.class)
                .extracting("errorType")
                .isEqualTo(ErrorType.INVALID_PARAMETER);

        when(workflowSnapshotStore.findActiveSnapshot("missing")).thenReturn(null);
        assertThatThrownBy(() -> service.getWorkflow("missing"))
                .isInstanceOf(AppException.class)
                .extracting("errorType")
                .isEqualTo(ErrorType.DATA_NOT_FOUND);

        WorkflowSnapshot bobSnapshot =
                new WorkflowSnapshot(
                        "WF-BOB", "bob", "Bob Flow", null, START, END, null, null, true, START, START, "bob", "bob");
        when(workflowSnapshotStore.findActiveSnapshot("WF-BOB")).thenReturn(bobSnapshot);

        assertThatThrownBy(() -> service.getWorkflow("WF-BOB"))
                .isInstanceOf(AppException.class)
                .extracting("errorType")
                .isEqualTo(ErrorType.ACCESS_DENIED);

        authenticateAs("admin", "ROLE_APP_ADMIN");
        assertThat(service.getWorkflow("WF-BOB").ownerUsername()).isEqualTo("bob");
    }

    @Test
    @DisplayName("updateWorkflow enforces state guards, normalizes fields, and evicts cache")
    void shouldEnforceUpdateStateGuardsAndEvictCache() {
        WorkflowEntity entity =
                WorkflowEntity.builder()
                        .identifier("WF-2")
                        .ownerUsername("alice")
                        .name("Old")
                        .normalizedName("old")
                        .startTime(START)
                        .endTime(END)
                        .isActive(true)
                        .build();
        when(workflowRepository.findByIdentifierAndIsActiveTrue("WF-2")).thenReturn(Optional.of(entity));
        when(workflowRepository.save(any(WorkflowEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        // SCHEDULED: window + metadata update allowed
        clock.setInstant(START.minusSeconds(30));
        WorkflowResponse updatedScheduled =
                service.updateWorkflow(
                        "WF-2", new UpdateWorkflowRequest("  New Name ", " Desc ", START, END.plusSeconds(60)));
        assertThat(updatedScheduled.name()).isEqualTo("New Name");
        verify(workflowSnapshotStore).evict("WF-2");

        // STARTED: metadata-only update allowed, window change rejected
        Instant updatedEnd = entity.getEndTime();
        clock.setInstant(START.plusSeconds(10));
        WorkflowResponse metadataOnly =
                service.updateWorkflow("WF-2", new UpdateWorkflowRequest("Meta Only", "Updated", START, updatedEnd));
        assertThat(metadataOnly.name()).isEqualTo("Meta Only");
        assertThat(metadataOnly.state()).isEqualTo(WorkflowState.STARTED);

        assertThatThrownBy(() ->
                        service.updateWorkflow(
                                "WF-2",
                                new UpdateWorkflowRequest("Meta Only", "Updated", START.plusSeconds(5), updatedEnd)))
                .isInstanceOf(AppException.class)
                .extracting("errorType")
                .isEqualTo(ErrorType.INVALID_STATE_TRANSITION);

        assertThatThrownBy(() ->
                        service.updateWorkflow(
                                "WF-2",
                                new UpdateWorkflowRequest("Meta Only", "Updated", START, updatedEnd.plusSeconds(5))))
                .isInstanceOf(AppException.class)
                .extracting("errorType")
                .isEqualTo(ErrorType.INVALID_STATE_TRANSITION);

        // ENDED: any update rejected
        clock.setInstant(updatedEnd);
        assertThatThrownBy(() ->
                        service.updateWorkflow("WF-2", new UpdateWorkflowRequest("Nope", null, START, updatedEnd)))
                .isInstanceOf(AppException.class)
                .extracting("errorType")
                .isEqualTo(ErrorType.INVALID_STATE_TRANSITION);
    }

    @Test
    @DisplayName("deleteWorkflow soft-deletes active workflow and evicts cache; missing returns 404")
    void shouldSoftDeleteAndEvictCache() {
        WorkflowEntity entity =
                WorkflowEntity.builder()
                        .identifier("WF-DEL")
                        .ownerUsername("alice")
                        .startTime(START)
                        .endTime(END)
                        .isActive(true)
                        .build();
        when(workflowRepository.findByIdentifierAndIsActiveTrue("WF-DEL")).thenReturn(Optional.of(entity));

        service.deleteWorkflow("WF-DEL");

        assertThat(entity.getIsActive()).isFalse();
        verify(workflowRepository).save(entity);
        verify(workflowSnapshotStore).evict("WF-DEL");

        when(workflowRepository.findByIdentifierAndIsActiveTrue("missing")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.deleteWorkflow("missing"))
                .isInstanceOf(AppException.class)
                .extracting("errorType")
                .isEqualTo(ErrorType.DATA_NOT_FOUND);
    }

    @Test
    @DisplayName("listWorkflows validates pagination bounds, supports all state filters, and returns immutable pages")
    void shouldListWorkflowsWithPaginationBoundsAndStateFilters() {
        assertThatThrownBy(() -> service.listWorkflows("alice", -1, 20, null))
                .isInstanceOf(AppException.class)
                .extracting("errorType")
                .isEqualTo(ErrorType.VALIDATION_FAILED);
        assertThatThrownBy(() -> service.listWorkflows("alice", 0, 0, null))
                .isInstanceOf(AppException.class)
                .extracting("errorType")
                .isEqualTo(ErrorType.VALIDATION_FAILED);
        assertThatThrownBy(() -> service.listWorkflows("alice", 0, 101, null))
                .isInstanceOf(AppException.class)
                .extracting("errorType")
                .isEqualTo(ErrorType.VALIDATION_FAILED);

        when(mongoTemplate.count(any(Query.class), eq(WorkflowEntity.class))).thenReturn(0L);
        when(mongoTemplate.find(any(Query.class), eq(WorkflowEntity.class))).thenReturn(List.of());

        WorkflowPageResponse empty = service.listWorkflows("alice", 0, 20, null);
        assertThat(empty.items()).isEmpty();
        assertThat(empty.totalPages()).isZero();

        WorkflowEntity entity =
                WorkflowEntity.builder()
                        .identifier("WF-L1")
                        .ownerUsername("alice")
                        .name("Listed")
                        .startTime(START)
                        .endTime(END)
                        .isActive(true)
                        .build();
        when(mongoTemplate.count(any(Query.class), eq(WorkflowEntity.class))).thenReturn(3L);
        when(mongoTemplate.find(any(Query.class), eq(WorkflowEntity.class))).thenReturn(List.of(entity));

        for (WorkflowState state : WorkflowState.values()) {
            WorkflowPageResponse page = service.listWorkflows("alice", 0, 2, state);
            assertThat(page.totalElements()).isEqualTo(3L);
            assertThat(page.totalPages()).isEqualTo(2);
            assertThat(page.items()).hasSize(1);
        }

        WorkflowPageResponse defensive = new WorkflowPageResponse(null, 0, 20, 0, 0);
        assertThat(defensive.items()).isEmpty();
    }

    private static void authenticateAs(String username, String role) {
        SecurityContextHolder.getContext()
                .setAuthentication(
                        new UsernamePasswordAuthenticationToken(
                                username, "n/a", List.of(new SimpleGrantedAuthority(role))));
    }

    private static final class MutableClock extends Clock {
        private Instant current;

        private MutableClock(Instant initial) {
            this.current = initial;
        }

        void setInstant(Instant instant) {
            this.current = instant;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }
    }
}

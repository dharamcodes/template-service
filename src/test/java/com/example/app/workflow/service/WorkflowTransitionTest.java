package com.example.app.workflow.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.app.exception.AppException;
import com.example.app.exception.constant.ErrorType;
import com.example.app.workflow.domain.WorkflowState;
import com.example.app.workflow.domain.WorkflowStateEvaluator;
import com.example.app.workflow.domain.WorkflowSubstate;
import com.example.app.workflow.mapper.WorkflowMapper;
import com.example.app.workflow.model.entity.WorkflowEntity;
import com.example.app.workflow.model.response.WorkflowResponse;
import com.example.app.workflow.repository.WorkflowRepository;
import com.example.app.workflow.service.impl.WorkflowServiceImpl;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

class WorkflowTransitionTest {

    private static final Instant START = Instant.parse("2026-12-21T10:00:00.000Z");
    private static final Instant MIDPOINT = Instant.parse("2026-12-21T10:05:00.000Z");
    private static final Instant END = Instant.parse("2026-12-21T10:10:00.000Z");

    private WorkflowRepository workflowRepository;
    private WorkflowSnapshotStore workflowSnapshotStore;
    private SimpleMeterRegistry meterRegistry;
    private WorkflowServiceImpl service;

    @BeforeEach
    void setUp() {
        workflowRepository = mock(WorkflowRepository.class);
        workflowSnapshotStore = mock(WorkflowSnapshotStore.class);
        meterRegistry = new SimpleMeterRegistry();
        service = createServiceAt(START.minusSeconds(60));
        SecurityContextHolder.getContext()
                .setAuthentication(
                        new UsernamePasswordAuthenticationToken(
                                "alice", "n/a", List.of(new SimpleGrantedAuthority("ROLE_APP_USER"))));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName(
            "startWorkflow from SCHEDULED retains scheduled midpoint, returns STARTED/FIRST_HALF, evicts cache, records metric")
    void shouldStartFromScheduledAndRetainMidpoint() {
        WorkflowEntity entity = activeEntity("WF-T1");
        when(workflowRepository.findByIdentifierAndIsActiveTrue("WF-T1")).thenReturn(Optional.of(entity));
        when(workflowRepository.save(any(WorkflowEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        WorkflowResponse res = service.startWorkflow("WF-T1");

        assertThat(res.state()).isEqualTo(WorkflowState.STARTED);
        assertThat(res.substate()).isEqualTo(WorkflowSubstate.FIRST_HALF);
        assertThat(res.midpoint()).isEqualTo(MIDPOINT);
        assertThat(res.actualStartedAt()).isEqualTo(START.minusSeconds(60));
        verify(workflowSnapshotStore).evict("WF-T1");
        assertThat(meterRegistry.counter("workflow.transitions.total", "action", "start", "outcome", "success").count())
                .isEqualTo(1.0);
    }

    @Test
    @DisplayName(
            "startWorkflow rejects STARTED and ENDED workflows with 409 INVALID_STATE_TRANSITION and rejected metric")
    void shouldRejectStartFromStartedAndEnded() {
        WorkflowEntity startedEntity = activeEntity("WF-S");
        startedEntity.setActualStartedAt(START.minusSeconds(120));
        when(workflowRepository.findByIdentifierAndIsActiveTrue("WF-S")).thenReturn(Optional.of(startedEntity));

        assertThatThrownBy(() -> service.startWorkflow("WF-S"))
                .isInstanceOf(AppException.class)
                .extracting("errorType")
                .isEqualTo(ErrorType.INVALID_STATE_TRANSITION);

        WorkflowEntity endedEntity = activeEntity("WF-E");
        endedEntity.setActualEndedAt(START.minusSeconds(90));
        when(workflowRepository.findByIdentifierAndIsActiveTrue("WF-E")).thenReturn(Optional.of(endedEntity));

        assertThatThrownBy(() -> service.startWorkflow("WF-E"))
                .isInstanceOf(AppException.class)
                .extracting("errorType")
                .isEqualTo(ErrorType.INVALID_STATE_TRANSITION);

        verify(workflowRepository, never()).save(any());
        verify(workflowSnapshotStore, never()).evict(any());
        assertThat(
                        meterRegistry
                                .counter("workflow.transitions.total", "action", "start", "outcome", "rejected")
                                .count())
                .isEqualTo(2.0);
    }

    @Test
    @DisplayName("endWorkflow succeeds from SCHEDULED and STARTED, rejects ENDED, evicts cache, and records metrics")
    void shouldEndFromScheduledAndStartedAndRejectEnded() {
        WorkflowEntity scheduled = activeEntity("WF-END-1");
        when(workflowRepository.findByIdentifierAndIsActiveTrue("WF-END-1")).thenReturn(Optional.of(scheduled));
        when(workflowRepository.save(any(WorkflowEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        WorkflowResponse endedFromScheduled = service.endWorkflow("WF-END-1");
        assertThat(endedFromScheduled.state()).isEqualTo(WorkflowState.ENDED);
        assertThat(endedFromScheduled.substate()).isNull();
        verify(workflowSnapshotStore).evict("WF-END-1");

        // Ending again -> 409 INVALID_STATE_TRANSITION
        assertThatThrownBy(() -> service.endWorkflow("WF-END-1"))
                .isInstanceOf(AppException.class)
                .extracting("errorType")
                .isEqualTo(ErrorType.INVALID_STATE_TRANSITION);

        // Ending a STARTED workflow -> 200 ENDED
        WorkflowEntity started = activeEntity("WF-END-2");
        started.setActualStartedAt(START.minusSeconds(90));
        when(workflowRepository.findByIdentifierAndIsActiveTrue("WF-END-2")).thenReturn(Optional.of(started));

        WorkflowResponse endedFromStarted = service.endWorkflow("WF-END-2");
        assertThat(endedFromStarted.state()).isEqualTo(WorkflowState.ENDED);
        assertThat(endedFromStarted.substate()).isNull();
        verify(workflowSnapshotStore).evict("WF-END-2");

        assertThat(meterRegistry.counter("workflow.transitions.total", "action", "end", "outcome", "success").count())
                .isEqualTo(2.0);
        assertThat(meterRegistry.counter("workflow.transitions.total", "action", "end", "outcome", "rejected").count())
                .isEqualTo(1.0);
    }

    @Test
    @DisplayName("OptimisticLockingFailureException propagates for 409 DATA_EXISTS without recording success metric")
    void shouldPropagateOptimisticLockingConflictWithoutSuccessMetric() {
        WorkflowEntity entity = activeEntity("WF-LOCK");
        when(workflowRepository.findByIdentifierAndIsActiveTrue("WF-LOCK")).thenReturn(Optional.of(entity));
        when(workflowRepository.save(any(WorkflowEntity.class)))
                .thenThrow(new OptimisticLockingFailureException("stale @Version"));

        assertThatThrownBy(() -> service.startWorkflow("WF-LOCK"))
                .isInstanceOf(OptimisticLockingFailureException.class);

        verify(workflowSnapshotStore, never()).evict("WF-LOCK");
        assertThat(meterRegistry.find("workflow.transitions.total").counter()).isNull();
    }

    private WorkflowServiceImpl createServiceAt(Instant fixedInstant) {
        return new WorkflowServiceImpl(
                workflowRepository,
                workflowSnapshotStore,
                new WorkflowStateEvaluator(),
                Mappers.getMapper(WorkflowMapper.class),
                mock(MongoTemplate.class),
                Clock.fixed(fixedInstant, ZoneOffset.UTC),
                meterRegistry);
    }

    private static WorkflowEntity activeEntity(String identifier) {
        return WorkflowEntity.builder()
                .identifier(identifier)
                .ownerUsername("alice")
                .name("Flow " + identifier)
                .normalizedName(("flow " + identifier))
                .startTime(START)
                .endTime(END)
                .isActive(true)
                .build();
    }
}

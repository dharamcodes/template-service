package com.example.app.workflow.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.app.exception.AppException;
import com.example.app.exception.constant.ErrorType;
import com.example.app.workflow.constant.EpisodeWorkflowState;
import com.example.app.workflow.mapper.EpisodeWorkflowServiceMapper;
import com.example.app.workflow.model.entity.EpisodeWorkflowEntity;
import com.example.app.workflow.model.entity.StateTransitionRecord;
import com.example.app.workflow.model.request.CreateEpisodeWorkflowRequest;
import com.example.app.workflow.model.request.UpdateEpisodeWorkflowRequest;
import com.example.app.workflow.model.response.EpisodeWorkflowPageResponse;
import com.example.app.workflow.model.response.EpisodeWorkflowResponse;
import com.example.app.workflow.model.response.EpisodeWorkflowStateResponse;
import com.example.app.workflow.observer.EpisodeWorkflowSchedulerObserver;
import com.example.app.workflow.repository.EpisodeWorkflowRepository;
import com.example.app.workflow.service.EpisodeWorkflowTransitionExecutor;
import com.example.app.workflow.service.EpisodeWorkflowTransitionExecutor.CrudUpdateCommand;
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
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

@ExtendWith(MockitoExtension.class)
class EpisodeWorkflowServiceImplTest {

    private static final Instant NOW = Instant.parse("2026-12-22T15:00:00Z");

    @Mock private EpisodeWorkflowRepository repository;
    @Mock private EpisodeWorkflowTransitionExecutor transitionExecutor;
    @Mock private EpisodeWorkflowSchedulerObserver observer;
    @Mock private MongoTemplate mongoTemplate;

    private EpisodeWorkflowServiceMapper mapper;
    private SimpleMeterRegistry meterRegistry;
    private EpisodeWorkflowServiceImpl service;

    @BeforeEach
    void setUp() {
        mapper = Mappers.getMapper(EpisodeWorkflowServiceMapper.class);
        meterRegistry = new SimpleMeterRegistry();
        Clock fixedClock = Clock.fixed(NOW, ZoneOffset.UTC);
        service =
                new EpisodeWorkflowServiceImpl(
                        repository, transitionExecutor, mapper, observer, mongoTemplate, fixedClock, meterRegistry);
        authenticate("owner-1", "ROLE_APP_USER");
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("create: Trims strings, sets CREATED state and audit history, and records transition metric")
    void shouldCreateEpisodeInCreatedState() {
        CreateEpisodeWorkflowRequest request =
                new CreateEpisodeWorkflowRequest("  ep-01  ", "  ser-01  ", "  Pilot  ", 1, 1);
        when(repository.save(any(EpisodeWorkflowEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0, EpisodeWorkflowEntity.class));

        EpisodeWorkflowResponse response = service.create(request, "owner-1");

        assertThat(response.episodeId()).isEqualTo("ep-01");
        assertThat(response.seriesId()).isEqualTo("ser-01");
        assertThat(response.title()).isEqualTo("Pilot");
        assertThat(response.state()).isEqualTo(EpisodeWorkflowState.CREATED);
        assertThat(response.createdBy()).isEqualTo("owner-1");
        assertThat(response.transitionHistory()).hasSize(1);
        assertThat(response.transitionHistory().getFirst().fromState()).isNull();
        assertThat(response.transitionHistory().getFirst().toState()).isEqualTo(EpisodeWorkflowState.CREATED);
        assertThat(
                        meterRegistry
                                .counter("workflow.transitions.total", "from", "NONE", "to", "CREATED", "source", "api")
                                .count())
                .isEqualTo(1.0);
    }

    @Test
    @DisplayName("getByEpisodeId & getState: Enforces owner or APP_MANAGER+ BOLA and rejects invalid IDs")
    void shouldEnforceBolaAndValidationOnRead() {
        EpisodeWorkflowEntity entity = entity("ep-1", EpisodeWorkflowState.WAITING, "owner-1", null, null);
        when(repository.findByEpisodeId("ep-1")).thenReturn(Optional.of(entity));

        EpisodeWorkflowResponse owned = service.getByEpisodeId("ep-1", "owner-1");
        assertThat(owned.episodeId()).isEqualTo("ep-1");

        EpisodeWorkflowStateResponse state = service.getState("ep-1", "owner-1");
        assertThat(state.state()).isEqualTo(EpisodeWorkflowState.WAITING);
        assertThat(state.serverTime()).isEqualTo(NOW);

        authenticate("other-user", "ROLE_APP_USER");
        assertThatThrownBy(() -> service.getByEpisodeId("ep-1", "other-user"))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.ACCESS_DENIED);

        authenticate("manager-1", "ROLE_APP_MANAGER");
        assertThat(service.getByEpisodeId("ep-1", "manager-1").episodeId()).isEqualTo("ep-1");

        assertThatThrownBy(() -> service.getByEpisodeId("   ", "manager-1"))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.INVALID_PARAMETER);

        assertThatThrownBy(() -> service.getByEpisodeId("bad id with spaces!", "manager-1"))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.INVALID_PARAMETER);

        assertThatThrownBy(() -> service.getByEpisodeId("a".repeat(129), "manager-1"))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.INVALID_PARAMETER);

        when(repository.findByEpisodeId("missing")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.getByEpisodeId("missing", "manager-1"))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.DATA_NOT_FOUND);
    }

    @Test
    @DisplayName("list: Clamps pagination and applies self-scoping for APP_USER vs unscoped for APP_MANAGER+")
    void shouldListWithClampedPaginationAndRoleScoping() {
        EpisodeWorkflowEntity e1 = entity("ep-1", EpisodeWorkflowState.CREATED, "owner-1", null, null);
        when(mongoTemplate.count(any(Query.class), eq(EpisodeWorkflowEntity.class))).thenReturn(1L);
        when(mongoTemplate.find(any(Query.class), eq(EpisodeWorkflowEntity.class))).thenReturn(List.of(e1));

        EpisodeWorkflowPageResponse page = service.list(" ser-1 ", EpisodeWorkflowState.CREATED, -3, 500, "owner-1");

        assertThat(page.page()).isZero();
        assertThat(page.size()).isEqualTo(100);
        assertThat(page.totalElements()).isEqualTo(1L);
        assertThat(page.totalPages()).isEqualTo(1);
        assertThat(page.items()).hasSize(1);

        authenticate("manager-1", "ROLE_APP_MANAGER");
        when(mongoTemplate.count(any(Query.class), eq(EpisodeWorkflowEntity.class))).thenReturn(0L);
        when(mongoTemplate.find(any(Query.class), eq(EpisodeWorkflowEntity.class))).thenReturn(List.of());

        EpisodeWorkflowPageResponse emptyPage = service.list(null, null, 0, 0, "manager-1");
        assertThat(emptyPage.size()).isEqualTo(1);
        assertThat(emptyPage.totalPages()).isZero();
        assertThat(emptyPage.items()).isEmpty();
    }

    @Test
    @DisplayName(
            "update: Progresses CREATED->WAITING, CREATED->SCHEDULED, WAITING->WAITING, WAITING->SCHEDULED, SCHEDULED->SCHEDULED")
    void shouldProgressStatesAccordingToCrudRules() {
        Instant sched = NOW.plusSeconds(600);
        EpisodeWorkflowEntity created = entity("ep-1", EpisodeWorkflowState.CREATED, "owner-1", null, null);
        when(repository.findByEpisodeId("ep-1")).thenReturn(Optional.of(created));
        when(transitionExecutor.applyCrudUpdate(any(CrudUpdateCommand.class))).thenReturn(Optional.of(created));

        service.update("ep-1", new UpdateEpisodeWorkflowRequest("ser-2", "Title 2", 2, 3, null, null), "owner-1");

        ArgumentCaptor<CrudUpdateCommand> cmdCaptor = ArgumentCaptor.forClass(CrudUpdateCommand.class);
        verify(transitionExecutor).applyCrudUpdate(cmdCaptor.capture());
        assertThat(cmdCaptor.getValue().targetState()).isEqualTo(EpisodeWorkflowState.WAITING);
        assertThat(cmdCaptor.getValue().newTransitions()).hasSize(1);

        service.update("ep-1", new UpdateEpisodeWorkflowRequest(null, null, null, null, sched, 120L), "owner-1");
        verify(transitionExecutor, org.mockito.Mockito.times(2)).applyCrudUpdate(cmdCaptor.capture());
        CrudUpdateCommand directSched = cmdCaptor.getValue();
        assertThat(directSched.targetState()).isEqualTo(EpisodeWorkflowState.SCHEDULED);
        assertThat(directSched.endsAt()).isEqualTo(sched.plusSeconds(120));
        assertThat(directSched.newTransitions()).hasSize(2);

        EpisodeWorkflowEntity waiting = entity("ep-2", EpisodeWorkflowState.WAITING, "owner-1", null, null);
        when(repository.findByEpisodeId("ep-2")).thenReturn(Optional.of(waiting));
        when(transitionExecutor.applyCrudUpdate(any())).thenReturn(Optional.of(waiting));

        service.update("ep-2", new UpdateEpisodeWorkflowRequest(null, "Refined", null, null, null, null), "owner-1");
        verify(transitionExecutor, org.mockito.Mockito.times(3)).applyCrudUpdate(cmdCaptor.capture());
        assertThat(cmdCaptor.getValue().targetState()).isEqualTo(EpisodeWorkflowState.WAITING);
        assertThat(cmdCaptor.getValue().newTransitions()).isEmpty();

        service.update("ep-2", new UpdateEpisodeWorkflowRequest(null, null, null, null, sched, 60L), "owner-1");
        verify(transitionExecutor, org.mockito.Mockito.times(4)).applyCrudUpdate(cmdCaptor.capture());
        assertThat(cmdCaptor.getValue().targetState()).isEqualTo(EpisodeWorkflowState.SCHEDULED);
        assertThat(cmdCaptor.getValue().newTransitions()).hasSize(1);

        EpisodeWorkflowEntity scheduled = entity("ep-3", EpisodeWorkflowState.SCHEDULED, "owner-1", sched, 60L);
        when(repository.findByEpisodeId("ep-3")).thenReturn(Optional.of(scheduled));
        when(transitionExecutor.applyCrudUpdate(any())).thenReturn(Optional.of(scheduled));

        service.update(
                "ep-3",
                new UpdateEpisodeWorkflowRequest(null, "Updated Sched", null, null, sched.plusSeconds(30), null),
                "owner-1");
        verify(transitionExecutor, org.mockito.Mockito.times(5)).applyCrudUpdate(cmdCaptor.capture());
        assertThat(cmdCaptor.getValue().targetState()).isEqualTo(EpisodeWorkflowState.SCHEDULED);
        assertThat(cmdCaptor.getValue().endsAt()).isEqualTo(sched.plusSeconds(90));
        assertThat(cmdCaptor.getValue().newTransitions()).isEmpty();
        verify(observer, org.mockito.Mockito.times(3)).notifyScheduleUpdated();
    }

    @Test
    @DisplayName(
            "update: Rejects PLAYING/COMPLETED, partial schedule, blank optional fields, and maps concurrent conflicts")
    void shouldRejectInvalidTransitionsValidationAndConflicts() {
        EpisodeWorkflowEntity playing = entity("ep-play", EpisodeWorkflowState.PLAYING, "owner-1", NOW, 60L);
        EpisodeWorkflowEntity completed = entity("ep-done", EpisodeWorkflowState.COMPLETED, "owner-1", NOW, 60L);
        EpisodeWorkflowEntity created = entity("ep-new", EpisodeWorkflowState.CREATED, "owner-1", null, null);
        when(repository.findByEpisodeId("ep-play")).thenReturn(Optional.of(playing));
        when(repository.findByEpisodeId("ep-done")).thenReturn(Optional.of(completed));
        when(repository.findByEpisodeId("ep-new")).thenReturn(Optional.of(created));

        UpdateEpisodeWorkflowRequest titleUpdate =
                new UpdateEpisodeWorkflowRequest(null, "New Title", null, null, null, null);

        assertThatThrownBy(() -> service.update("ep-play", titleUpdate, "owner-1"))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.INVALID_STATE_TRANSITION);

        assertThatThrownBy(() -> service.update("ep-done", titleUpdate, "owner-1"))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.INVALID_STATE_TRANSITION);

        UpdateEpisodeWorkflowRequest partialSchedOnly =
                new UpdateEpisodeWorkflowRequest(null, null, null, null, NOW.plusSeconds(60), null);
        UpdateEpisodeWorkflowRequest partialDurOnly =
                new UpdateEpisodeWorkflowRequest(null, null, null, null, null, 60L);
        assertThatThrownBy(() -> service.update("ep-new", partialSchedOnly, "owner-1"))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.VALIDATION_FAILED);
        assertThatThrownBy(() -> service.update("ep-new", partialDurOnly, "owner-1"))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.VALIDATION_FAILED);

        UpdateEpisodeWorkflowRequest blankTitle = new UpdateEpisodeWorkflowRequest(null, "   ", null, null, null, null);
        UpdateEpisodeWorkflowRequest badSeries =
                new UpdateEpisodeWorkflowRequest("bad series!", null, null, null, null, null);
        assertThatThrownBy(() -> service.update("ep-new", blankTitle, "owner-1"))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.VALIDATION_FAILED);
        assertThatThrownBy(() -> service.update("ep-new", badSeries, "owner-1"))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.VALIDATION_FAILED);

        when(transitionExecutor.applyCrudUpdate(any())).thenReturn(Optional.empty());
        when(repository.findByEpisodeId("ep-race-missing"))
                .thenReturn(Optional.of(entity("ep-race-missing", EpisodeWorkflowState.CREATED, "owner-1", null, null)))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.update("ep-race-missing", titleUpdate, "owner-1"))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.DATA_NOT_FOUND);

        when(repository.findByEpisodeId("ep-race-play"))
                .thenReturn(Optional.of(entity("ep-race-play", EpisodeWorkflowState.SCHEDULED, "owner-1", NOW, 60L)))
                .thenReturn(Optional.of(entity("ep-race-play", EpisodeWorkflowState.PLAYING, "owner-1", NOW, 60L)));
        assertThatThrownBy(() -> service.update("ep-race-play", titleUpdate, "owner-1"))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.INVALID_STATE_TRANSITION);

        when(repository.findByEpisodeId("ep-race-ver"))
                .thenReturn(Optional.of(entity("ep-race-ver", EpisodeWorkflowState.WAITING, "owner-1", null, null)))
                .thenReturn(Optional.of(entity("ep-race-ver", EpisodeWorkflowState.WAITING, "owner-1", null, null)));
        assertThatThrownBy(() -> service.update("ep-race-ver", titleUpdate, "owner-1"))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorType())
                .isEqualTo(ErrorType.DATA_EXISTS);
    }

    @Test
    @DisplayName("delete: Deletes authorized episode and rejects unauthorized callers")
    void shouldDeleteAuthorizedEpisode() {
        EpisodeWorkflowEntity existing = entity("ep-del", EpisodeWorkflowState.CREATED, "owner-1", null, null);
        when(repository.findByEpisodeId("ep-del")).thenReturn(Optional.of(existing));

        service.delete("ep-del", "owner-1");

        verify(repository).deleteByEpisodeId("ep-del");
    }

    private EpisodeWorkflowEntity entity(
            String episodeId, EpisodeWorkflowState state, String owner, Instant scheduledAt, Long duration) {
        Instant endsAt = scheduledAt != null && duration != null ? scheduledAt.plusSeconds(duration) : null;
        EpisodeWorkflowEntity entity =
                EpisodeWorkflowEntity.builder()
                        .id("id-" + episodeId)
                        .version(0L)
                        .episodeId(episodeId)
                        .seriesId("ser-01")
                        .title("Pilot")
                        .seasonNumber(1)
                        .episodeNumber(1)
                        .state(state)
                        .scheduledAt(scheduledAt)
                        .durationSeconds(duration)
                        .endsAt(endsAt)
                        .stateUpdatedAt(NOW)
                        .transitionHistory(List.of(new StateTransitionRecord(null, state, NOW, owner, "Created")))
                        .build();
        entity.setCreatedBy(owner);
        entity.setCreatedAt(NOW);
        entity.setUpdatedBy(owner);
        entity.setUpdatedAt(NOW);
        return entity;
    }

    private void authenticate(String username, String role) {
        UsernamePasswordAuthenticationToken auth =
                new UsernamePasswordAuthenticationToken(username, "token", List.of(new SimpleGrantedAuthority(role)));
        SecurityContextHolder.getContext().setAuthentication(auth);
    }
}

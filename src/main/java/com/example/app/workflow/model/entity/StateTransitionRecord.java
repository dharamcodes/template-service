package com.example.app.workflow.model.entity;

import com.example.app.workflow.constant.EpisodeWorkflowState;
import java.time.Instant;

public record StateTransitionRecord(
        EpisodeWorkflowState fromState,
        EpisodeWorkflowState toState,
        Instant transitionedAt,
        String actor,
        String reason) {}

package com.example.app.workflow.domain;

/** Derived lifecycle state of a workflow evaluated against the current UTC instant. */
public enum WorkflowState {
    SCHEDULED,
    STARTED,
    ENDED
}

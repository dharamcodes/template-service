package com.example.app.workflow.domain;

/** Derived substate active only while a workflow is in {@link WorkflowState#STARTED}. */
public enum WorkflowSubstate {
    FIRST_HALF,
    SECOND_HALF
}

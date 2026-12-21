package com.example.app.workflow.service;

import com.example.app.workflow.domain.WorkflowState;
import com.example.app.workflow.model.request.CreateWorkflowRequest;
import com.example.app.workflow.model.request.UpdateWorkflowRequest;
import com.example.app.workflow.model.response.WorkflowPageResponse;
import com.example.app.workflow.model.response.WorkflowResponse;

/** Narrow service contract for owner-scoped workflow CRUD operations. */
public interface WorkflowService {

    WorkflowResponse createWorkflow(CreateWorkflowRequest request, String callerUsername);

    WorkflowResponse getWorkflow(String identifier);

    WorkflowPageResponse listWorkflows(String callerUsername, int page, int size, WorkflowState stateFilter);

    WorkflowResponse updateWorkflow(String identifier, UpdateWorkflowRequest request);

    void deleteWorkflow(String identifier);

    WorkflowResponse startWorkflow(String identifier);

    WorkflowResponse endWorkflow(String identifier);
}

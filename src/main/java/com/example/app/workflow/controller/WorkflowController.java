package com.example.app.workflow.controller;

import com.example.app.security.helper.IdentityContextUtils;
import com.example.app.workflow.domain.WorkflowState;
import com.example.app.workflow.model.request.CreateWorkflowRequest;
import com.example.app.workflow.model.request.UpdateWorkflowRequest;
import com.example.app.workflow.model.response.WorkflowPageResponse;
import com.example.app.workflow.model.response.WorkflowResponse;
import com.example.app.workflow.service.WorkflowService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/workflows")
public class WorkflowController {

    private final WorkflowService workflowService;

    @PostMapping
    public ResponseEntity<WorkflowResponse> create(@Valid @RequestBody CreateWorkflowRequest request) {
        String callerUsername = IdentityContextUtils.requireAuthenticatedUsername();
        return ResponseEntity.status(HttpStatus.CREATED).body(workflowService.createWorkflow(request, callerUsername));
    }

    @GetMapping("/{identifier}")
    public ResponseEntity<WorkflowResponse> get(@PathVariable String identifier) {
        return ResponseEntity.ok(workflowService.getWorkflow(identifier));
    }

    @GetMapping
    public ResponseEntity<WorkflowPageResponse> list(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(required = false) WorkflowState state) {
        String callerUsername = IdentityContextUtils.requireAuthenticatedUsername();
        return ResponseEntity.ok(workflowService.listWorkflows(callerUsername, page, size, state));
    }

    @PutMapping("/{identifier}")
    public ResponseEntity<WorkflowResponse> update(
            @PathVariable String identifier, @Valid @RequestBody UpdateWorkflowRequest request) {
        return ResponseEntity.ok(workflowService.updateWorkflow(identifier, request));
    }

    @DeleteMapping("/{identifier}")
    public ResponseEntity<Void> delete(@PathVariable String identifier) {
        workflowService.deleteWorkflow(identifier);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{identifier}/start")
    public ResponseEntity<WorkflowResponse> start(@PathVariable String identifier) {
        return ResponseEntity.ok(workflowService.startWorkflow(identifier));
    }

    @PostMapping("/{identifier}/end")
    public ResponseEntity<WorkflowResponse> end(@PathVariable String identifier) {
        return ResponseEntity.ok(workflowService.endWorkflow(identifier));
    }
}

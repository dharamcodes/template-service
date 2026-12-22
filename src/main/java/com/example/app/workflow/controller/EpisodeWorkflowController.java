package com.example.app.workflow.controller;

import com.example.app.security.helper.IdentityContextUtils;
import com.example.app.workflow.constant.EpisodeWorkflowState;
import com.example.app.workflow.model.request.CreateEpisodeWorkflowRequest;
import com.example.app.workflow.model.request.UpdateEpisodeWorkflowRequest;
import com.example.app.workflow.model.response.EpisodeWorkflowPageResponse;
import com.example.app.workflow.model.response.EpisodeWorkflowResponse;
import com.example.app.workflow.model.response.EpisodeWorkflowStateResponse;
import com.example.app.workflow.service.EpisodeWorkflowService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/episodes")
public class EpisodeWorkflowController {

    private final EpisodeWorkflowService episodeWorkflowService;

    @PostMapping
    public ResponseEntity<EpisodeWorkflowResponse> create(@Valid @RequestBody CreateEpisodeWorkflowRequest request) {
        String caller = IdentityContextUtils.requireAuthenticatedUsername();
        return ResponseEntity.status(HttpStatus.CREATED).body(episodeWorkflowService.create(request, caller));
    }

    @GetMapping("/{episodeId}")
    public ResponseEntity<EpisodeWorkflowResponse> get(@PathVariable String episodeId) {
        String caller = IdentityContextUtils.requireAuthenticatedUsername();
        return ResponseEntity.ok(episodeWorkflowService.getByEpisodeId(episodeId, caller));
    }

    @GetMapping("/{episodeId}/state")
    public ResponseEntity<EpisodeWorkflowStateResponse> getState(@PathVariable String episodeId) {
        String caller = IdentityContextUtils.requireAuthenticatedUsername();
        return ResponseEntity.ok(episodeWorkflowService.getState(episodeId, caller));
    }

    @GetMapping
    public ResponseEntity<EpisodeWorkflowPageResponse> list(
            @RequestParam(required = false) String seriesId,
            @RequestParam(required = false) EpisodeWorkflowState state,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        String caller = IdentityContextUtils.requireAuthenticatedUsername();
        return ResponseEntity.ok(episodeWorkflowService.list(seriesId, state, page, size, caller));
    }

    @PutMapping("/{episodeId}")
    public ResponseEntity<EpisodeWorkflowResponse> update(
            @PathVariable String episodeId, @Valid @RequestBody UpdateEpisodeWorkflowRequest request) {
        String caller = IdentityContextUtils.requireAuthenticatedUsername();
        return ResponseEntity.ok(episodeWorkflowService.update(episodeId, request, caller));
    }

    @DeleteMapping("/{episodeId}")
    public ResponseEntity<Void> delete(@PathVariable String episodeId) {
        String caller = IdentityContextUtils.requireAuthenticatedUsername();
        episodeWorkflowService.delete(episodeId, caller);
        return ResponseEntity.noContent().build();
    }
}

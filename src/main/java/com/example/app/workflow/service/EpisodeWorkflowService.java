package com.example.app.workflow.service;

import com.example.app.workflow.constant.EpisodeWorkflowState;
import com.example.app.workflow.model.request.CreateEpisodeWorkflowRequest;
import com.example.app.workflow.model.request.UpdateEpisodeWorkflowRequest;
import com.example.app.workflow.model.response.EpisodeWorkflowPageResponse;
import com.example.app.workflow.model.response.EpisodeWorkflowResponse;
import com.example.app.workflow.model.response.EpisodeWorkflowStateResponse;

public interface EpisodeWorkflowService {

    EpisodeWorkflowResponse create(CreateEpisodeWorkflowRequest request, String caller);

    EpisodeWorkflowResponse getByEpisodeId(String episodeId, String caller);

    EpisodeWorkflowStateResponse getState(String episodeId, String caller);

    EpisodeWorkflowPageResponse list(String seriesId, EpisodeWorkflowState state, int page, int size, String caller);

    EpisodeWorkflowResponse update(String episodeId, UpdateEpisodeWorkflowRequest request, String caller);

    void delete(String episodeId, String caller);
}

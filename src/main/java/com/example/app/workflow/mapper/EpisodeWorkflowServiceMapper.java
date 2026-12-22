package com.example.app.workflow.mapper;

import com.example.app.common.config.DefaultMapperConfig;
import com.example.app.common.mapper.BaseMapper;
import com.example.app.common.mapper.MapperType;
import com.example.app.workflow.model.entity.EpisodeWorkflowEntity;
import com.example.app.workflow.model.request.CreateEpisodeWorkflowRequest;
import com.example.app.workflow.model.response.EpisodeWorkflowResponse;
import com.example.app.workflow.model.response.EpisodeWorkflowStateResponse;
import java.time.Instant;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

@Mapper(config = DefaultMapperConfig.class)
public interface EpisodeWorkflowServiceMapper
        extends BaseMapper<EpisodeWorkflowEntity, CreateEpisodeWorkflowRequest, EpisodeWorkflowResponse> {

    @Override
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "state", ignore = true)
    @Mapping(target = "scheduledAt", ignore = true)
    @Mapping(target = "durationSeconds", ignore = true)
    @Mapping(target = "endsAt", ignore = true)
    @Mapping(target = "stateUpdatedAt", ignore = true)
    @Mapping(target = "transitionHistory", ignore = true)
    EpisodeWorkflowEntity requestToEntity(CreateEpisodeWorkflowRequest request);

    @Override
    EpisodeWorkflowResponse entityToResponse(EpisodeWorkflowEntity entity);

    @Mapping(target = "serverTime", source = "serverTime")
    EpisodeWorkflowStateResponse toStateResponse(EpisodeWorkflowEntity entity, Instant serverTime);

    @Override
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "episodeId", ignore = true)
    @Mapping(target = "state", ignore = true)
    @Mapping(target = "scheduledAt", ignore = true)
    @Mapping(target = "durationSeconds", ignore = true)
    @Mapping(target = "endsAt", ignore = true)
    @Mapping(target = "stateUpdatedAt", ignore = true)
    @Mapping(target = "transitionHistory", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    void merge(CreateEpisodeWorkflowRequest request, @MappingTarget EpisodeWorkflowEntity entity);

    @Override
    default MapperType getType() {
        return MapperType.EPISODE_WORKFLOW_MAPPER;
    }
}

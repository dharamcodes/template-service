package com.example.app.workflow.mapper;

import com.example.app.common.config.DefaultMapperConfig;
import com.example.app.workflow.domain.WorkflowSnapshot;
import com.example.app.workflow.domain.WorkflowStateEvaluation;
import com.example.app.workflow.model.entity.WorkflowEntity;
import com.example.app.workflow.model.request.CreateWorkflowRequest;
import com.example.app.workflow.model.request.UpdateWorkflowRequest;
import com.example.app.workflow.model.response.WorkflowResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

@Mapper(config = DefaultMapperConfig.class)
public interface WorkflowMapper {

    @Mapping(target = "active", expression = "java(Boolean.TRUE.equals(entity.getIsActive()))")
    WorkflowSnapshot toSnapshot(WorkflowEntity entity);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "identifier", ignore = true)
    @Mapping(target = "ownerUsername", ignore = true)
    @Mapping(target = "normalizedName", ignore = true)
    @Mapping(target = "actualStartedAt", ignore = true)
    @Mapping(target = "actualEndedAt", ignore = true)
    @Mapping(target = "isActive", ignore = true)
    WorkflowEntity toEntity(CreateWorkflowRequest request);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "identifier", ignore = true)
    @Mapping(target = "ownerUsername", ignore = true)
    @Mapping(target = "normalizedName", ignore = true)
    @Mapping(target = "actualStartedAt", ignore = true)
    @Mapping(target = "actualEndedAt", ignore = true)
    @Mapping(target = "isActive", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    void merge(UpdateWorkflowRequest request, @MappingTarget WorkflowEntity entity);

    @Mapping(target = "midpoint", source = "evaluation.midpoint")
    @Mapping(target = "state", source = "evaluation.state")
    @Mapping(target = "substate", source = "evaluation.substate")
    @Mapping(target = "isActive", expression = "java(Boolean.TRUE.equals(entity.getIsActive()))")
    WorkflowResponse toResponse(WorkflowEntity entity, WorkflowStateEvaluation evaluation);

    @Mapping(target = "midpoint", source = "evaluation.midpoint")
    @Mapping(target = "state", source = "evaluation.state")
    @Mapping(target = "substate", source = "evaluation.substate")
    @Mapping(target = "isActive", source = "snapshot.active")
    WorkflowResponse toResponse(WorkflowSnapshot snapshot, WorkflowStateEvaluation evaluation);
}

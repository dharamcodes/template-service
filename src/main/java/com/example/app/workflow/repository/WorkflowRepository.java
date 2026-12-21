package com.example.app.workflow.repository;

import com.example.app.workflow.model.entity.WorkflowEntity;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface WorkflowRepository extends MongoRepository<WorkflowEntity, String> {

    Optional<WorkflowEntity> findByIdentifierAndIsActiveTrue(String identifier);

    Optional<WorkflowEntity> findByIdentifier(String identifier);
}

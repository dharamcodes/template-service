package com.example.app.workflow.repository;

import com.example.app.workflow.model.entity.EpisodeWorkflowEntity;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface EpisodeWorkflowRepository extends MongoRepository<EpisodeWorkflowEntity, String> {

    Optional<EpisodeWorkflowEntity> findByEpisodeId(String episodeId);

    long deleteByEpisodeId(String episodeId);
}

package com.example.app.workflow.model.entity;

import com.example.app.common.model.entity.BaseEntity;
import com.example.app.workflow.constant.EpisodeWorkflowState;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@Document(collection = "episode_workflows")
public class EpisodeWorkflowEntity extends BaseEntity {

    @Id private String id;

    @Version private Long version;

    private String episodeId;

    private String seriesId;

    private String title;

    private Integer seasonNumber;

    private Integer episodeNumber;

    private EpisodeWorkflowState state;

    private Instant scheduledAt;

    private Long durationSeconds;

    private Instant endsAt;

    private Instant stateUpdatedAt;

    @Builder.Default private List<StateTransitionRecord> transitionHistory = new ArrayList<>();
}

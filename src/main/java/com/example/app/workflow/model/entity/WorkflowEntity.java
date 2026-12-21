package com.example.app.workflow.model.entity;

import com.example.app.common.identifier.annotation.Base32IdGen;
import com.example.app.common.identifier.annotation.Identifier;
import com.example.app.common.model.entity.BaseEntity;
import java.time.Instant;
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
@Base32IdGen
@EqualsAndHashCode(callSuper = true)
@Document(collection = "workflows")
public class WorkflowEntity extends BaseEntity {

    @Id private String id;

    @Version private Long version;

    @Identifier private String identifier;

    private String ownerUsername;

    private String name;

    private String normalizedName;

    private String description;

    private Instant startTime;

    private Instant endTime;

    private Instant actualStartedAt;

    private Instant actualEndedAt;

    private Boolean isActive;
}

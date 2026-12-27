package com.example.app.traffic.model.entity;

import com.example.app.common.model.entity.BaseEntity;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

/** Shared-collection tenant membership binding an authenticated username to an isolated tenantId. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@Document(collection = "tenant_memberships")
public class TenantMembershipEntity extends BaseEntity {

    @Id private String id;

    @Version private Long version;

    private String tenantId;

    private String username;

    private boolean active;
}

package com.example.app.traffic.model.entity;

import com.example.app.common.model.entity.BaseEntity;
import com.example.app.traffic.constant.DeviceStatus;
import com.example.app.traffic.constant.DeviceType;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

/** Tenant-scoped roadside enforcement device with M:N bindings to reusable {@link RuleEntity} IDs. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@Document(collection = "traffic_devices")
public class DeviceEntity extends BaseEntity {

    @Id private String id;

    @Version private Long version;

    private String tenantId;

    private String deviceCode;

    private DeviceType deviceType;

    private String location;

    private DeviceStatus status;

    private List<String> boundRuleIds;
}

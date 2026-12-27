package com.example.app.traffic.model.entity;

import com.example.app.common.model.entity.BaseEntity;
import com.example.app.traffic.constant.RuleType;
import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

/** Reusable tenant-scoped violation rule persisted in {@code traffic_rules}. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@Document(collection = "traffic_rules")
public class RuleEntity extends BaseEntity {

    @Id private String id;

    @Version private Long version;

    private String tenantId;

    private String ruleCode;

    private String name;

    private RuleType ruleType;

    private Integer maxSpeedKmh;

    private Integer graceKmh;

    private Integer minRedDurationMillis;

    private BigDecimal fineAmount;

    private String currency;

    private boolean active;
}

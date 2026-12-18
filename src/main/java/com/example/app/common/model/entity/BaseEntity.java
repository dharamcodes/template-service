package com.example.app.common.model.entity;

import java.time.Instant;
import lombok.Data;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;

@Data
public class BaseEntity {

    @CreatedBy private String createdBy;

    @CreatedDate private Instant createdAt;

    @LastModifiedBy private String updatedBy;

    @LastModifiedDate private Instant updatedAt;
}

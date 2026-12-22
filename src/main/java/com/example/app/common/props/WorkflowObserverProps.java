package com.example.app.common.props;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Data
@Validated
@ConfigurationProperties(prefix = "app.workflow.observer")
public class WorkflowObserverProps {

    private boolean enabled = true;

    @Min(50)
    @Max(60000)
    private long pollIntervalMillis = 250L;

    @Min(1)
    @Max(100)
    private int batchSize = 100;

    @Min(100)
    @Max(25000)
    private long shutdownTimeoutMillis = 5000L;
}

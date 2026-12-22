package com.example.app.common.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class WorkflowConfig {

    @Bean
    public Clock workflowClock() {
        return Clock.systemUTC();
    }
}

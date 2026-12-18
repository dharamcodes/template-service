package com.example.app.common.config;

import com.example.app.security.helper.IdentityContextUtils;
import java.util.Optional;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.AuditorAware;
import org.springframework.data.mongodb.config.EnableMongoAuditing;

@Configuration
@EnableMongoAuditing
public class MongoAuditConfig {

    private static final String SYSTEM_AUDITOR = "system:internal";

    @Bean
    public AuditorAware<String> auditorProvider() {
        return () -> IdentityContextUtils.currentAuthenticatedUsername().or(() -> Optional.of(SYSTEM_AUDITOR));
    }
}

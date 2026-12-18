package com.example.app.exception.config;

import com.example.app.exception.ServerException;
import com.example.app.exception.constant.ErrorType;
import java.util.Optional;
import java.util.Properties;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;
import org.springframework.core.io.ClassPathResource;

@Configuration
public class MessageConfig {

    @Bean
    public MessageSource messageSource() {
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("messages/message.yml"));
        Properties properties =
                Optional.ofNullable(yaml.getObject()).orElseThrow(() -> new ServerException(ErrorType.INTERNAL_ERROR));
        ReloadableResourceBundleMessageSource messageSource = new ReloadableResourceBundleMessageSource();
        messageSource.setCommonMessages(properties);
        messageSource.setDefaultEncoding("UTF-8");
        return messageSource;
    }
}

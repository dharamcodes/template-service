package com.example.app.common.props;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "app.security.default-user")
public record DefaultUserProps(boolean enabled, String username, String password, String email, boolean syncPassword) {

    @ConstructorBinding
    public DefaultUserProps {}

    public DefaultUserProps(boolean enabled, String username, String password, String email) {
        this(enabled, username, password, email, false);
    }

    @Override
    public String toString() {
        return "DefaultUserProps[enabled=" + enabled + ", username=" + username + ", email=" + email + "]";
    }
}

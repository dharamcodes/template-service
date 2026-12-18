package com.example.app.security.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Builder;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/** Immutable configuration properties for JWT signing and token expiration lifetimes. */
@Builder
@Validated
@ConfigurationProperties(prefix = "app.security.jwt")
public record JwtProperties(
        String secret,
        @DefaultValue("60") @Min(1) @Max(1440) long expirationMinutes,
        @DefaultValue("15") @Min(1) @Max(60) long resetPasswordExpiry) {

    @Override
    public String toString() {
        return "JwtProperties[expirationMinutes="
                + expirationMinutes
                + ", resetPasswordExpiry="
                + resetPasswordExpiry
                + "]";
    }
}

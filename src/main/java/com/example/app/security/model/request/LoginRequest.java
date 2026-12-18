package com.example.app.security.model.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Builder;

@Builder
public record LoginRequest(
        @NotBlank(message = "User name cannot be blank")
                @Size(max = 64, message = "User name must not exceed 64 characters")
                String userName,
        @NotBlank(message = "Password cannot be blank")
                @Size(max = 72, message = "Password must not exceed 72 characters")
                String password) {

    @Override
    public String toString() {
        return "LoginRequest[userName=" + userName + "]";
    }
}

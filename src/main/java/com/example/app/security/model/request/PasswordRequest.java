package com.example.app.security.model.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Builder;

@Builder
public record PasswordRequest(
        @NotBlank(message = "Username must not be blank")
                @Size(max = 64, message = "Username must not exceed 64 characters")
                String userName,
        @Size(max = 72, message = "Current password must not exceed 72 characters") String currentPassword,
        @NotBlank(message = "Password must not be blank")
                @Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters")
                String password,
        @NotBlank(message = "Confirm password must not be blank")
                @Size(min = 8, max = 72, message = "Confirm password must be between 8 and 72 characters")
                String confirmPassword) {

    @Override
    public String toString() {
        return "PasswordRequest[userName=" + userName + "]";
    }
}

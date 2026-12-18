package com.example.app.security.model.request;

import com.example.app.security.constant.RoleType;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Builder;

@Builder(toBuilder = true)
public record IdentityRequest(
        @Email(message = "Invalid email format")
                @NotBlank(message = "Email cannot be blank")
                @Size(max = 254, message = "Email must not exceed 254 characters")
                String email,
        @NotBlank(message = "User name cannot be blank")
                @Size(min = 3, max = 64, message = "User name must be between 3 and 64 characters")
                @Pattern(regexp = "^[A-Za-z0-9._-]+$", message = "User name contains invalid characters")
                String userName,
        @NotBlank(message = "Password cannot be blank")
                @Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters")
                String password,
        @NotNull(message = "Role cannot be null") RoleType role,
        Boolean isActive) {

    @Override
    public String toString() {
        return "IdentityRequest[userName=" + userName + ", role=" + role + ", isActive=" + isActive + "]";
    }
}

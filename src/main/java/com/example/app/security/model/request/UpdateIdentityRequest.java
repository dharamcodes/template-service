package com.example.app.security.model.request;

import com.example.app.security.constant.RoleType;
import jakarta.validation.constraints.Size;
import lombok.Builder;

/** Bounded immutable partial-update DTO for {@code PUT /api/v1/auth/update/{userName}}. */
@Builder(toBuilder = true)
public record UpdateIdentityRequest(
        @Size(max = 254, message = "Email must not exceed 254 characters") String email,
        @Size(max = 72, message = "Current password must not exceed 72 characters") String currentPassword,
        @Size(max = 72, message = "Password must not exceed 72 characters") String password,
        RoleType role,
        Boolean isActive) {

    @Override
    public String toString() {
        return "UpdateIdentityRequest[role=" + role + ", isActive=" + isActive + "]";
    }
}

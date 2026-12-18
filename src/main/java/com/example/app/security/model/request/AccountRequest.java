package com.example.app.security.model.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Builder;

@Builder(toBuilder = true)
public record AccountRequest(
        @NotBlank(message = "User name cannot be blank")
                @Size(max = 100, message = "Name must not exceed 100 characters")
                String name,
        @Email(message = "Invalid email format")
                @NotBlank(message = "Email cannot be blank")
                @Size(max = 254, message = "Email must not exceed 254 characters")
                String email,
        @Size(max = 64, message = "Identifier must not exceed 64 characters") String identifier,
        @NotNull(message = "Phone number cannot be null")
                @Min(value = 1000000000L, message = "Phone number must be at least 10 digits")
                @Max(value = 999999999999L, message = "Phone number must be at most 12 digits")
                Long phoneNumber,
        Boolean isActive) {}

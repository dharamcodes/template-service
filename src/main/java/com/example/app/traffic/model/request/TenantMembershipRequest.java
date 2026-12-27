package com.example.app.traffic.model.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Request payload to authorize a user inside a specific tenant. */
public record TenantMembershipRequest(@NotBlank @Size(min = 3, max = 64) String username) {}

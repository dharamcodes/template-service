package com.example.app.traffic.model.response;

import java.time.Instant;

/** Immutable representation of a user's membership status within a tenant. */
public record TenantMembershipResponse(String tenantId, String username, boolean active, Instant updatedAt) {}

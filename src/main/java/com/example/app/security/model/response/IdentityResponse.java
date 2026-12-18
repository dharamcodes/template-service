package com.example.app.security.model.response;

import com.example.app.security.constant.RoleType;
import lombok.Builder;

@Builder
public record IdentityResponse(String userName, RoleType role, Boolean isActive) {}

package com.example.app.security.model.response;

import lombok.Builder;

@Builder
public record AccountResponse(String name, String email, String identifier, Long phoneNumber, Boolean isActive) {}

package com.example.app.exception.model;

import java.time.Instant;
import lombok.Builder;

@Builder
public record ServerErrorModel(String message, String errorCode, Instant timestamp, String uri) {}

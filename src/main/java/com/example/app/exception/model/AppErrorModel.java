package com.example.app.exception.model;

import java.time.Instant;
import lombok.Builder;

@Builder
public record AppErrorModel(String message, String errorCode, Instant timestamp) {}

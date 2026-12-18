package com.example.app.security.constant;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Distinguishes JWT token purposes independently from persisted user roles. */
@Getter
@RequiredArgsConstructor
public enum TokenType {
    ACCESS("ACCESS"),
    PASSWORD_RESET("PASSWORD_RESET");

    private final String value;
}

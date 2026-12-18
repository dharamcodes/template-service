package com.example.app.security.helper;

import lombok.experimental.UtilityClass;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@UtilityClass
public class IdentityEmailHelper {

    /**
     * Dispatches a password-reset notification without ever logging the plaintext token. Replace with an SMTP /
     * transactional email provider in production deployments.
     */
    public boolean sendPasswordResetEmail(String recipient, String token) {
        if (recipient == null || recipient.isBlank() || token == null || token.isBlank()) {
            return false;
        }
        log.info("Password reset notification queued (delivery stub active)");
        return true;
    }

    public void sendEmail(String recipient, String subject, String body) {
        log.debug("Email delivery stub invoked");
    }
}

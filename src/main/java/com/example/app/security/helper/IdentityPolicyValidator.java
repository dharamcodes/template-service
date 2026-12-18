package com.example.app.security.helper;

import com.example.app.exception.AppException;
import com.example.app.exception.ServerException;
import com.example.app.exception.constant.ErrorType;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.util.StringUtils;

/** Stateless identity normalization, credential policy validation, and SHA-256 token hashing utilities. */
@UtilityClass
public class IdentityPolicyValidator {

    private static final int MAX_EMAIL_LENGTH = 254;
    private static final int MIN_PASSWORD_LENGTH = 8;
    private static final int MAX_BCRYPT_PASSWORD_BYTES = 72;
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^@\\s]+@[^@\\s.]+(?:\\.[^@\\s.]+)+$");
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[A-Za-z0-9._-]{3,64}$");
    private static final Set<String> RESERVED_USERNAMES =
            Set.of("system", "anonymoususer", "root", "admin", "administrator", "superuser", "null", "undefined");
    private static final Set<String> BOOTSTRAP_RESERVED_USERNAMES = Set.of("system", "anonymoususer");

    public String normalizeUserName(String userName) {
        return userName == null ? null : userName.trim();
    }

    public String normalizeEmail(String email) {
        return StringUtils.hasText(email) ? email.trim().toLowerCase(Locale.ROOT) : null;
    }

    public boolean isValidEmail(String normalizedEmail) {
        return StringUtils.hasText(normalizedEmail)
                && normalizedEmail.length() <= MAX_EMAIL_LENGTH
                && EMAIL_PATTERN.matcher(normalizedEmail).matches();
    }

    public void validateUserName(String resolvedUserName, boolean bootstrap) {
        if (!StringUtils.hasText(resolvedUserName)
                || !USERNAME_PATTERN.matcher(resolvedUserName).matches()
                || isReservedUserName(resolvedUserName, bootstrap)) {
            throw new AppException(ErrorType.INVALID_PARAMETER);
        }
    }

    public String requireValidNormalizedEmail(String rawEmail) {
        String normalized = normalizeEmail(rawEmail);
        if (!isValidEmail(normalized)) {
            throw new AppException(ErrorType.INVALID_EMAIL_FORMAT);
        }
        return normalized;
    }

    public void validatePasswordPolicy(String password) {
        if (!StringUtils.hasText(password) || password.length() < MIN_PASSWORD_LENGTH || exceedsBcryptLimit(password)) {
            throw new AppException(ErrorType.INVALID_CREDENTIALS_FORMAT);
        }
        boolean hasLetter = password.chars().anyMatch(Character::isLetter);
        boolean hasDigit = password.chars().anyMatch(Character::isDigit);
        if (!hasLetter || !hasDigit) {
            throw new AppException(ErrorType.INVALID_CREDENTIALS_FORMAT);
        }
    }

    public boolean exceedsBcryptLimit(String password) {
        return password != null && password.getBytes(StandardCharsets.UTF_8).length > MAX_BCRYPT_PASSWORD_BYTES;
    }

    public void verifyCurrentPassword(String currentPassword, String storedHash, PasswordEncoder passwordEncoder) {
        if (!StringUtils.hasText(currentPassword)
                || exceedsBcryptLimit(currentPassword)
                || !passwordEncoder.matches(currentPassword, storedHash)) {
            throw new AppException(ErrorType.PASSWORD_MISMATCH);
        }
    }

    public String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new ServerException(ErrorType.INTERNAL_ERROR, "SHA-256 algorithm unavailable", ex);
        }
    }

    private static boolean isReservedUserName(String userName, boolean bootstrap) {
        String lower = userName.toLowerCase(Locale.ROOT);
        return (bootstrap ? BOOTSTRAP_RESERVED_USERNAMES : RESERVED_USERNAMES).contains(lower);
    }
}

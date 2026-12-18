package com.example.app.security.helper;

import com.example.app.exception.constant.ErrorType;
import com.example.app.exception.model.AppErrorModel;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import lombok.experimental.UtilityClass;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import tools.jackson.databind.json.JsonMapper;

/** Shared canonical JSON error writer for servlet security filters and Spring Security entry points. */
@UtilityClass
public class SecurityErrorResponseWriter {

    private static final JsonMapper JSON_MAPPER = new JsonMapper();

    public void write(HttpServletResponse response, HttpStatus status, ErrorType errorType, String message)
            throws IOException {
        write(response, status, errorType.getErrorCode(), message, null, null);
    }

    public void write(
            HttpServletResponse response,
            HttpStatus status,
            ErrorType errorType,
            String message,
            String headerName,
            String headerValue)
            throws IOException {
        write(response, status, errorType.getErrorCode(), message, headerName, headerValue);
    }

    public void write(
            HttpServletResponse response,
            HttpStatus status,
            String errorCode,
            String message,
            String headerName,
            String headerValue)
            throws IOException {
        if (response.isCommitted()) {
            return;
        }
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        if (headerName != null && headerValue != null) {
            response.setHeader(headerName, headerValue);
        }

        AppErrorModel payload =
                AppErrorModel.builder().errorCode(errorCode).message(message).timestamp(Instant.now()).build();
        try (PrintWriter writer = response.getWriter()) {
            JSON_MAPPER.writeValue(writer, payload);
        }
    }
}

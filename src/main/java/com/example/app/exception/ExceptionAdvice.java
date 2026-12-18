package com.example.app.exception;

import com.example.app.exception.constant.ErrorType;
import com.example.app.exception.model.AppErrorModel;
import com.example.app.exception.model.ServerErrorModel;
import com.example.app.security.helper.IdentityContextUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.time.Instant;
import java.util.Locale;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.MessageSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@Slf4j
@RestControllerAdvice
@RequiredArgsConstructor
public class ExceptionAdvice {

    private final MessageSource messageSource;

    @ExceptionHandler(ServerException.class)
    public ResponseEntity<ServerErrorModel> handle(ServerException serverException, HttpServletRequest request) {
        log.error(
                "Server error occurred, message='{}', type={}",
                IdentityContextUtils.sanitizeForLog(serverException.getMessage()),
                serverException.getErrorType(),
                serverException);
        ErrorType errorType = serverException.getErrorType();
        return ResponseEntity.status(errorType.getCode())
                .body(
                        ServerErrorModel.builder()
                                .errorCode(errorType.getErrorCode())
                                .timestamp(Instant.now())
                                .message(resolveMessage(errorType))
                                .uri(request.getRequestURI())
                                .build());
    }

    @ExceptionHandler(AppException.class)
    public ResponseEntity<AppErrorModel> handle(AppException appException) {
        log.warn(
                "Application error occurred, message='{}', type={}",
                IdentityContextUtils.sanitizeForLog(appException.getMessage()),
                appException.getErrorType());
        return buildAppErrorResponse(appException.getErrorType());
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<AppErrorModel> handleAccessDenied(AccessDeniedException ex) {
        log.warn("Authorization denied: {}", IdentityContextUtils.sanitizeForLog(ex.getMessage()));
        return buildAppErrorResponse(ErrorType.ACCESS_DENIED);
    }

    @ExceptionHandler({DuplicateKeyException.class, OptimisticLockingFailureException.class})
    public ResponseEntity<AppErrorModel> handleConflict(Exception ex) {
        log.warn("Persistence conflict occurred: {}", ex.getClass().getSimpleName());
        return buildAppErrorResponse(ErrorType.DATA_EXISTS);
    }

    @ExceptionHandler(ResourceAccessException.class)
    public ResponseEntity<AppErrorModel> handleUpstreamTimeout(ResourceAccessException ex) {
        log.error("Upstream network/timeout error: {}", IdentityContextUtils.sanitizeForLog(ex.getMessage()));
        return buildAppErrorResponse(ErrorType.GATEWAY_TIMEOUT);
    }

    @ExceptionHandler(RestClientResponseException.class)
    public ResponseEntity<AppErrorModel> handleUpstreamHttpError(RestClientResponseException ex) {
        log.error("Upstream HTTP error status={}", ex.getStatusCode().value());
        return buildAppErrorResponse(ErrorType.BAD_GATEWAY);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<AppErrorModel> handleUnreadableJson(HttpMessageNotReadableException ex) {
        log.warn("Malformed JSON or unreadable request body ({})", ex.getClass().getSimpleName());
        return buildAppErrorResponse(ErrorType.INVALID_JSON_FORMAT);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<AppErrorModel> handleMethodArgumentNotValid(MethodArgumentNotValidException ex) {
        String failedFields =
                ex.getBindingResult().getFieldErrors().stream()
                        .map(error -> IdentityContextUtils.sanitizeForLog(error.getField()) + ":" + error.getCode())
                        .collect(Collectors.joining(", "));
        log.warn("Request validation failed on fields [{}]", failedFields);
        return buildAppErrorResponse(ErrorType.VALIDATION_FAILED);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<AppErrorModel> handleConstraintViolation(ConstraintViolationException ex) {
        String violations =
                ex.getConstraintViolations().stream()
                        .map(v -> IdentityContextUtils.sanitizeForLog(String.valueOf(v.getPropertyPath())))
                        .collect(Collectors.joining(", "));
        log.warn("Constraint validation failed on paths [{}]", violations);
        return buildAppErrorResponse(ErrorType.VALIDATION_FAILED);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<AppErrorModel> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        log.warn("Invalid parameter type for '{}'", IdentityContextUtils.sanitizeForLog(ex.getName()));
        return buildAppErrorResponse(ErrorType.INVALID_PARAMETER);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<AppErrorModel> handleMissingParam(MissingServletRequestParameterException ex) {
        log.warn("Missing required parameter '{}'", IdentityContextUtils.sanitizeForLog(ex.getParameterName()));
        return buildAppErrorResponse(ErrorType.MISSING_PARAMETER);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<AppErrorModel> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        log.warn("HTTP method not allowed: {}", IdentityContextUtils.sanitizeForLog(ex.getMethod()));
        return buildAppErrorResponse(ErrorType.METHOD_NOT_ALLOWED);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<AppErrorModel> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex) {
        String mediaType = ex.getContentType() != null ? ex.getContentType().toString() : "none";
        log.warn("Unsupported media type: {}", IdentityContextUtils.sanitizeForLog(mediaType));
        return buildAppErrorResponse(ErrorType.UNSUPPORTED_MEDIA_TYPE);
    }

    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<AppErrorModel> handleUnexpectedRuntime(RuntimeException runtimeException) {
        log.error("Unhandled runtime exception", runtimeException);
        return buildAppErrorResponse(ErrorType.INTERNAL_ERROR);
    }

    private ResponseEntity<AppErrorModel> buildAppErrorResponse(ErrorType errorType) {
        return ResponseEntity.status(errorType.getCode())
                .body(
                        AppErrorModel.builder()
                                .errorCode(errorType.getErrorCode())
                                .timestamp(Instant.now())
                                .message(resolveMessage(errorType))
                                .build());
    }

    private String resolveMessage(ErrorType errorType) {
        return messageSource.getMessage(errorType.getMessage(), null, errorType.getMessage(), Locale.ENGLISH);
    }
}

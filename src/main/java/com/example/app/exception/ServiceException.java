package com.example.app.exception;

import com.example.app.exception.constant.ErrorType;
import java.util.Objects;
import lombok.Getter;

/**
 * Sealed root exception for all domain ({@link AppException}) and infrastructure/configuration ({@link
 * ServerException}) errors mapped canonically through {@link ErrorType}.
 */
@Getter
public abstract sealed class ServiceException extends RuntimeException permits AppException, ServerException {

    private final ErrorType errorType;

    protected ServiceException(ErrorType errorType) {
        this(errorType, Objects.requireNonNull(errorType, "ErrorType must not be null").getMessage());
    }

    protected ServiceException(ErrorType errorType, String detailMessage) {
        super(detailMessage);
        this.errorType = Objects.requireNonNull(errorType, "ErrorType must not be null");
    }

    protected ServiceException(ErrorType errorType, Throwable cause) {
        this(errorType, Objects.requireNonNull(errorType, "ErrorType must not be null").getMessage(), cause);
    }

    protected ServiceException(ErrorType errorType, String detailMessage, Throwable cause) {
        super(detailMessage, cause);
        this.errorType = Objects.requireNonNull(errorType, "ErrorType must not be null");
    }
}

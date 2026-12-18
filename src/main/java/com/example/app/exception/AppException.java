package com.example.app.exception;

import com.example.app.exception.constant.ErrorType;

/** Client- or domain-level exception carrying a canonical {@link ErrorType}. */
public final class AppException extends ServiceException {

    public AppException(ErrorType errorType) {
        super(errorType);
    }

    public AppException(ErrorType errorType, String detailMessage) {
        super(errorType, detailMessage);
    }

    public AppException(ErrorType errorType, Throwable cause) {
        super(errorType, cause);
    }

    public AppException(ErrorType errorType, String detailMessage, Throwable cause) {
        super(errorType, detailMessage, cause);
    }
}

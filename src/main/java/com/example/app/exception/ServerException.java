package com.example.app.exception;

import com.example.app.exception.constant.ErrorType;

/** Server-, upstream-, or startup-configuration exception carrying a canonical {@link ErrorType}. */
public final class ServerException extends ServiceException {

    public ServerException(ErrorType errorType) {
        super(errorType);
    }

    public ServerException(ErrorType errorType, String detailMessage) {
        super(errorType, detailMessage);
    }

    public ServerException(ErrorType errorType, Throwable cause) {
        super(errorType, cause);
    }

    public ServerException(ErrorType errorType, String detailMessage, Throwable cause) {
        super(errorType, detailMessage, cause);
    }
}

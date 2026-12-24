package com.muro_akhaladze.gym_task.exceptions;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * A business error with an HTTP status, a machine-readable code and a message KEY (not text).
 * {@link GlobalExceptionHandler} turns the key into a sentence in the client's language
 * (messages.properties = Georgian, messages_en.properties = English), filling in {@code args}.
 * Example: {@code new ApiException("NOT_FOUND", HttpStatus.NOT_FOUND, "error.training.notFound", 99)}.
 */
@Getter
public class ApiException extends RuntimeException {

    private final HttpStatus httpStatus;
    private final String errorCode;
    private final String messageKey;
    private final transient Object[] args;

    public ApiException(String errorCode, HttpStatus httpStatus, String messageKey, Object... args) {
        super(messageKey); // the key (never user secrets) is what ends up in logs
        this.errorCode = errorCode;
        this.httpStatus = httpStatus;
        this.messageKey = messageKey;
        this.args = args;
    }

    /** For server-side failures: keeps the original exception so its stack trace is logged. */
    public static ApiException serverError(String errorCode, String messageKey, Throwable cause) {
        ApiException ex = new ApiException(errorCode, HttpStatus.INTERNAL_SERVER_ERROR, messageKey);
        ex.initCause(cause);
        return ex;
    }
}

package com.banklab.calculator.exception;

import org.springframework.http.HttpStatus;

import java.util.List;

/**
 * An error that the user should see as a clear message (Lab L6/L10).
 * GlobalExceptionHandler turns it into the { code, message, details } answer.
 */
public class CalculationException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final List<String> details;

    public CalculationException(HttpStatus status, String code, String message, List<String> details) {
        super(message);
        this.status = status;
        this.code = code;
        this.details = details == null ? List.of() : List.copyOf(details);
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }

    public List<String> getDetails() {
        return details;
    }

    public static CalculationException badRequest(String code, String message, String... details) {
        return new CalculationException(HttpStatus.BAD_REQUEST, code, message, List.of(details));
    }

    public static CalculationException unauthorized(String code, String message) {
        return new CalculationException(HttpStatus.UNAUTHORIZED, code, message, List.of());
    }

    public static CalculationException forbidden(String code, String message) {
        return new CalculationException(HttpStatus.FORBIDDEN, code, message, List.of());
    }

    public static CalculationException notFound(String code, String message) {
        return new CalculationException(HttpStatus.NOT_FOUND, code, message, List.of());
    }

    public static CalculationException unavailable(String code, String message) {
        return new CalculationException(HttpStatus.SERVICE_UNAVAILABLE, code, message, List.of());
    }

    public static CalculationException badGateway(String code, String message) {
        return new CalculationException(HttpStatus.BAD_GATEWAY, code, message, List.of());
    }
}

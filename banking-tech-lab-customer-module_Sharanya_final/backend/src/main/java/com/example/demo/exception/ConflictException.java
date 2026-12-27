package com.example.demo.exception;

/** Maps to HTTP 409 with the swagger ErrorResponse shape (status/message/code). */
public class ConflictException extends RuntimeException {

    private final String code;

    public ConflictException(String message, String code) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}

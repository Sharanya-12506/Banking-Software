package com.example.demo.exception;

/** Maps to HTTP 404 with the swagger ErrorResponse shape (status/message/code). */
public class ResourceNotFoundException extends RuntimeException {

    private final String code;

    public ResourceNotFoundException(String message, String code) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}

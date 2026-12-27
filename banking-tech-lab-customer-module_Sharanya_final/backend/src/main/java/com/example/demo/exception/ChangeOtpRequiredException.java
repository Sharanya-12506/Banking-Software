package com.example.demo.exception;

/** Maps to HTTP 403 with code CHANGE_OTP_REQUIRED: a detail change was sent without a valid, verified change OTP. */
public class ChangeOtpRequiredException extends RuntimeException {
    public ChangeOtpRequiredException(String message) {
        super(message);
    }
}

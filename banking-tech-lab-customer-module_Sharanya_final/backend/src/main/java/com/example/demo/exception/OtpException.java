package com.example.demo.exception;

import org.springframework.http.HttpStatus;

/**
 * An emailed one-time code was refused, with a code the screen can show a specific message for:
 * OTP_INVALID (wrong code), OTP_EXPIRED, OTP_TOO_MANY_ATTEMPTS, or OTP_RESEND_WAIT (asked again too soon).
 */
public class OtpException extends RuntimeException {

    public static final String INVALID = "OTP_INVALID";
    public static final String EXPIRED = "OTP_EXPIRED";
    public static final String TOO_MANY_ATTEMPTS = "OTP_TOO_MANY_ATTEMPTS";
    public static final String RESEND_WAIT = "OTP_RESEND_WAIT";

    private final String code;
    private final HttpStatus status;

    private OtpException(String code, HttpStatus status, String message) {
        super(message);
        this.code = code;
        this.status = status;
    }

    public static OtpException invalid() {
        return new OtpException(INVALID, HttpStatus.BAD_REQUEST, "That code is not correct. Check the email and try again.");
    }

    public static OtpException expired() {
        return new OtpException(EXPIRED, HttpStatus.BAD_REQUEST, "This code has expired. Request a new code.");
    }

    public static OtpException tooManyAttempts() {
        return new OtpException(TOO_MANY_ATTEMPTS, HttpStatus.TOO_MANY_REQUESTS,
                "Too many incorrect codes. Request a new code.");
    }

    public static OtpException resendWait() {
        return new OtpException(RESEND_WAIT, HttpStatus.TOO_MANY_REQUESTS,
                "Wait one minute before requesting another email code.");
    }

    public static OtpException tooManyRequests() {
        return new OtpException(RESEND_WAIT, HttpStatus.TOO_MANY_REQUESTS,
                "Too many codes requested. Try again in an hour.");
    }

    public String getCode() {
        return code;
    }

    public HttpStatus getStatus() {
        return status;
    }
}

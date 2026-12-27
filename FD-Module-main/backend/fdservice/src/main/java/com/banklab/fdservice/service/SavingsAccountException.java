package com.banklab.fdservice.service;

import org.springframework.http.HttpStatus;

import lombok.Getter;

/** A savings rule was broken (limit reached, insufficient balance, not your account ...); carries its HTTP status. */
@Getter
public class SavingsAccountException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public SavingsAccountException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }
}

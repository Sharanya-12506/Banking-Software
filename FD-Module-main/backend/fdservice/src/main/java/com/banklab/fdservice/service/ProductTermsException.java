package com.banklab.fdservice.service;

import lombok.Getter;

/**
 * The booking breaks a rule of the product or its rate row: the product isn't
 * ACTIVE, or the rate is for another product, category, tenure, amount or date.
 * Maps to 422 with {@link #getCode()} as the error code.
 */
@Getter
public class ProductTermsException extends RuntimeException {

    private final String code;

    public ProductTermsException(String code, String message) {
        super(message);
        this.code = code;
    }
}

package com.banklab.fdservice.service;

/**
 * The product service says this product cannot take this FD deposit: not ACTIVE, not an FD, or the
 * amount is outside its limits. Maps to 422 in GlobalExceptionHandler.
 */
public class ProductNotEligibleException extends RuntimeException {

    private final String code;

    public ProductNotEligibleException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}

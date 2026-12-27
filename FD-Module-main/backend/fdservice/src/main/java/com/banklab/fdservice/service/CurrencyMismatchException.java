package com.banklab.fdservice.service;

/**
 * The request's currencyCode differs from the product's currency. A product is
 * offered in exactly one currency, so the FD must be booked in it. Maps to 422.
 */
public class CurrencyMismatchException extends RuntimeException {

    public CurrencyMismatchException(String productCode, String productCurrency, String requestedCurrency) {
        super("Product " + productCode + " is offered in " + productCurrency
                + " only; currencyCode " + requestedCurrency + " is not allowed");
    }
}

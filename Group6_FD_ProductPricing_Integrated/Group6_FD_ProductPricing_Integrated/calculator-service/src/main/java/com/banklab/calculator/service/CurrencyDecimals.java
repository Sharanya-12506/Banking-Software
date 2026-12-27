package com.banklab.calculator.service;

import java.util.Currency;
import java.util.Locale;

/**
 * Minor-unit digits for an ISO 4217 code (INR 2, JPY 0, KWD 3), from the JDK's ISO 4217 table: the same rule as
 * the FD service's CurrencyDecimals, so a calculator quote rounds the way the booked deposit will.
 */
public final class CurrencyDecimals {

    public static final int DEFAULT_DECIMALS = 2;

    private CurrencyDecimals() {
    }

    public static int forCurrency(String currencyCode) {
        if (currencyCode == null || currencyCode.isBlank()) {
            return DEFAULT_DECIMALS;
        }
        try {
            int digits = Currency.getInstance(currencyCode.trim().toUpperCase(Locale.ROOT)).getDefaultFractionDigits();
            return digits < 0 ? DEFAULT_DECIMALS : digits;
        } catch (IllegalArgumentException e) {
            return DEFAULT_DECIMALS;
        }
    }
}

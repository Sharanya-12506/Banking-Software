package com.example.demo.util;

import java.util.Locale;

/** Format checks for classification-typed values (KYC documents and contact details). */
public final class ValueValidator {

    private ValueValidator() {
    }

    /**
     * @param typeValue the classification value, e.g. AADHAAR, PAN, MOBILE, EMAIL
     * @param value     the value the user entered
     * @throws IllegalArgumentException (mapped to HTTP 400) if the value has the wrong format
     */
    public static void validate(String typeValue, String value) {
        if (typeValue == null || value == null) {
            return;
        }
        String v = value.trim();
        switch (typeValue.toUpperCase(Locale.ROOT)) {
            case "AADHAAR" -> require(v.matches("\\d{12}"), "Aadhaar number must be 12 digits");
            case "PAN" -> require(v.toUpperCase(Locale.ROOT).matches("[A-Z]{5}[0-9]{4}[A-Z]"), "PAN must look like ABCDE1234F");
            case "PASSPORT" -> require(v.toUpperCase(Locale.ROOT).matches("[A-Z][0-9]{7}"), "Passport number must look like A1234567");
            case "MOBILE" -> require(v.matches("\\+?\\d{10,15}"), "Mobile number must be 10 to 15 digits");
            case "EMAIL" -> require(v.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"), "Email address is not valid");
            default -> {
                // no format rule for other types
            }
        }
    }

    private static void require(boolean ok, String message) {
        if (!ok) {
            throw new IllegalArgumentException(message);
        }
    }
}

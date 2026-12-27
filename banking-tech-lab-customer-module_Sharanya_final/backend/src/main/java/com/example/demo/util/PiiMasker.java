package com.example.demo.util;

/** PII masking for identifiers and contact values (Banking Tech Lab: "Customer Module - PII Masking"). */
public final class PiiMasker {

    private PiiMasker() {
    }

    /** Keeps only the last 4 characters: 123456789012 -> ********9012. */
    public static String maskId(String value) {
        if (value == null) {
            return null;
        }
        int n = value.length();
        if (n <= 4) {
            return "*".repeat(n);
        }
        return "*".repeat(n - 4) + value.substring(n - 4);
    }

    /** Emails keep the first character and the domain (j*****@example.com); anything else keeps the last 4. */
    public static String maskContact(String value) {
        if (value == null) {
            return null;
        }
        int at = value.indexOf('@');
        if (at > 0) {
            return value.charAt(0) + "*".repeat(Math.max(at - 1, 3)) + value.substring(at);
        }
        return maskId(value);
    }
}

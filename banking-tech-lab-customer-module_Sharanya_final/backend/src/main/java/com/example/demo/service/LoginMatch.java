package com.example.demo.service;

import com.example.demo.entity.AuthUser;

import java.util.Locale;

/**
 * Whether a login's registered email and phone are the customer's, for linking an existing login to a new customer.
 * Both must match; one is not enough. Formatting is ignored: email case and spaces; phone spaces, dashes and the
 * country-code prefix (+91 98765-43210 equals 9876543210). The officer's typed values are what the customer record
 * stores; the login's are only compared.
 */
public record LoginMatch(boolean complete, boolean emailMatches, boolean phoneMatches) {

    public static LoginMatch of(AuthUser login, String typedEmail, String typedPhone) {
        String email = email(typedEmail);
        String phone = digits(typedPhone);
        boolean complete = !email.isEmpty() && phone.length() >= 6;
        return new LoginMatch(complete,
                !email.isEmpty() && email.equals(email(login.getUsrEmail())),
                complete && samePhone(phone, digits(login.getUsrPhone())));
    }

    /** What stops the link, or null when both details match. */
    public String problem() {
        if (!complete) {
            return "Enter the customer's email and phone to check them against the login.";
        }
        if (!emailMatches && !phoneMatches) {
            return "The login's email address and phone number don't match the customer's.";
        }
        if (!emailMatches) {
            return "The login's email address doesn't match the customer's.";
        }
        if (!phoneMatches) {
            return "The login's phone number doesn't match the customer's.";
        }
        return null;
    }

    static String email(String value) {
        return value == null ? "" : value.replaceAll("\\s", "").toLowerCase(Locale.ROOT);
    }

    static String digits(String value) {
        return value == null ? "" : value.replaceAll("\\D", "");
    }

    /** Same number, allowing a country code of up to 3 digits in front of one of them. */
    static boolean samePhone(String a, String b) {
        if (a.isEmpty() || b.isEmpty()) {
            return false;
        }
        String longer = a.length() >= b.length() ? a : b;
        String shorter = longer == a ? b : a;
        return longer.endsWith(shorter) && longer.length() - shorter.length() <= 3 && shorter.length() >= 6;
    }

    /** p***@gmail.com */
    public static String maskEmail(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        int at = value.indexOf('@');
        return at <= 0 ? "***" : value.charAt(0) + "***" + value.substring(at);
    }

    /** +91 ******3210 */
    public static String maskPhone(String value) {
        String d = digits(value);
        if (d.isEmpty()) {
            return null;
        }
        String last4 = d.length() <= 4 ? d : d.substring(d.length() - 4);
        String prefix = value.trim().startsWith("+") && d.length() > 10 ? "+" + d.substring(0, d.length() - 10) + " " : "";
        return prefix + "******" + last4;
    }
}

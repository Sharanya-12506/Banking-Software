package com.example.demo.util;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Username rules. Usernames are not case sensitive ("Priya" and "priya" are the same login) and the spaces around
 * one are ignored. New usernames use letters, numbers, dots, underscores and hyphens, 3 to 50 characters, and may not
 * look like a customer ID (CUST00000001), so a customer ID typed at sign-in can never mean two different logins.
 * Logins created before these rules keep working as they are.
 */
public final class Usernames {

    public static final String ALLOWED = "^[A-Za-z0-9._-]{3,50}$";
    public static final String RULE_MESSAGE =
            "Username must be 3 to 50 characters: letters, numbers, dots, underscores and hyphens only";
    public static final String CUSTOMER_ID_MESSAGE =
            "A username cannot look like a customer ID (CUST followed by numbers). Choose another username";

    private static final Pattern CUSTOMER_ID = Pattern.compile("^CUST\\d+$", Pattern.CASE_INSENSITIVE);

    private Usernames() {
    }

    /** The username as typed, without the spaces around it. */
    public static String clean(String username) {
        return username == null ? null : username.trim();
    }

    /** The case-free form used to compare usernames (and to key sign-in lockouts). */
    public static String key(String username) {
        return username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
    }

    public static boolean looksLikeCustomerId(String text) {
        return text != null && CUSTOMER_ID.matcher(text.trim()).matches();
    }
}

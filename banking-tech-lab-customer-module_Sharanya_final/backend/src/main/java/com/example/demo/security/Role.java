package com.example.demo.security;

import java.util.Locale;

/**
 * The three application roles (A3.1 — "User roles ER: CUSTOMER,
 * BANK_OFFICER, ADMIN").
 *
 * <p><b>Design decision (enum, not a reference table):</b> the ER diagram
 * models {@code AUTH_USERS.USR_ROLE} as a plain {@code VARCHAR(20)} business
 * field — there is no separate {@code ROLE} lookup entity the way
 * {@code CUSTOMER_CATEGORY} is a real lookup table for
 * {@code CUST_CATEGORY_CODE}. Roles are a small, fixed, code-controlled set
 * that doesn't need admin-editable rows or its own audit trail, so they're
 * modeled as an application-level enum instead of a database-driven lookup.
 * The swagger contract mirrors this with its own closed {@code Role} enum
 * schema ({@code CUSTOMER | BANK_OFFICER | ADMIN}).
 *
 * <p>The database column stays a plain string ({@code AuthUser.usrRole})
 * so the JPA mapping, JWT "role" claim, and JSON DTOs are
 * unaffected; this enum is the single place that defines which strings are
 * valid and gives every other class in the RBAC chain (JWT issuance,
 * {@code @PreAuthorize} checks, service-layer filtering) one canonical,
 * type-safe reference instead of ad hoc string literals.
 */
public enum Role {
    CUSTOMER,
    BANK_OFFICER,
    ADMIN;

    /**
     * Parses a role coming from user input (a request body, a stored
     * column value, a JWT claim) case-insensitively, trimming whitespace.
     *
     * @throws IllegalArgumentException if {@code value} isn't one of the
     *         three known roles — callers decide how to turn that into a
     *         400/401/403 response (e.g. {@code InvalidRoleException}).
     */
    public static Role fromString(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("role must not be blank");
        }
        try {
            return Role.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unknown role: " + value);
        }
    }

    /** The Spring Security authority name for this role, e.g. "ROLE_ADMIN". */
    public String authority() {
        return "ROLE_" + name();
    }
}

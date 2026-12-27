package com.banklab.calculator.service;

import com.banklab.calculator.exception.CalculationException;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Customer categories and their built-in add-ons (Lab L6 / L11 "rate matrix").
 * Used when calculator.rates.source=LOCAL, and for the category names in every mode.
 *
 * Codes are the calculator's own names. product-service calls Senior Citizen
 * SENIOR_CITIZEN, so SENIOR is translated when product rates are looked up.
 */
public final class CategoryCatalog {

    public record Category(String code, String name, BigDecimal additionalRatePercent) {
    }

    private static final Map<String, Category> LOCAL = new LinkedHashMap<>();

    static {
        add("GENERAL", "General", "0.00");
        add("WOMEN", "Women", "0.10");
        add("SENIOR", "Senior Citizen", "1.00");
        add("SUPER_SENIOR", "Super Senior Citizen", "1.50");
        add("EMPLOYEE", "Employee", "1.00");
        add("MILITARY", "Military", "0.25");
        add("PREMIUM_USER", "Premium User", "2.00");
    }

    /** Calculator code -> product-service code, where they differ. */
    private static final Map<String, String> PRODUCT_CODE = Map.of("SENIOR", "SENIOR_CITIZEN");

    /** Customer-service code -> calculator code, where they differ (customer module calls General REGULAR). */
    private static final Map<String, String> CUSTOMER_CODE = Map.of("REGULAR", "GENERAL", "SENIOR_CITIZEN", "SENIOR");

    private CategoryCatalog() {
    }

    private static void add(String code, String name, String addOn) {
        LOCAL.put(code, new Category(code, name, new BigDecimal(addOn)));
    }

    public static Map<String, Category> local() {
        return LOCAL;
    }

    /** Upper-case, trimmed code. */
    public static String normalize(String raw) {
        return raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
    }

    /**
     * Accepts a category code (SENIOR) or its display name (Senior Citizen, as in Lab L6)
     * and returns the code, or 400 if it is unknown.
     */
    public static String requireKnown(String raw) {
        String code = normalize(raw);
        if (LOCAL.containsKey(code)) {
            return code;
        }
        for (Category c : LOCAL.values()) {
            if (c.name().equalsIgnoreCase(raw == null ? "" : raw.trim())) {
                return c.code();
            }
        }
        throw CalculationException.badRequest("UNKNOWN_CATEGORY",
                "Unknown customer category: " + raw,
                "Choose one of: " + String.join(", ", LOCAL.keySet()));
    }

    public static Optional<Category> findLocal(String code) {
        return Optional.ofNullable(LOCAL.get(normalize(code)));
    }

    /** A category code from the customer service, translated to the calculator's code. */
    public static String fromCustomerCode(String customerCode) {
        String code = normalize(customerCode);
        return CUSTOMER_CODE.getOrDefault(code, code);
    }

    public static String toProductCode(String calculatorCode) {
        String code = normalize(calculatorCode);
        return PRODUCT_CODE.getOrDefault(code, code);
    }

    public static String toCalculatorCode(String productCode) {
        String code = normalize(productCode);
        for (Map.Entry<String, String> e : PRODUCT_CODE.entrySet()) {
            if (e.getValue().equals(code)) {
                return e.getKey();
            }
        }
        return code;
    }
}

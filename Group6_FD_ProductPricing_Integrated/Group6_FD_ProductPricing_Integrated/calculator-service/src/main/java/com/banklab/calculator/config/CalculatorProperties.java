package com.banklab.calculator.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * All "calculator.*" settings from application.properties, in one typed object.
 * Relaxed binding maps e.g. calculator.customer.senior-age -> customer.seniorAge.
 */
@ConfigurationProperties(prefix = "calculator")
public record CalculatorProperties(
        Rates rates,
        Jwt jwt,
        Categories categories,
        Customer customer,
        DevAuth devAuth,
        Product product,
        Report report) {

    /** LOCAL = built-in table, PRODUCT = product-service. */
    public record Rates(String source) {
    }

    public record Jwt(String secret, boolean secretBase64, long expirySeconds) {
    }

    /** PROFILE = categories of the logged-in customer, REQUEST = ticked on the page. */
    public record Categories(String source) {
    }

    /**
     * DEV = built-in demo users, REMOTE = Group 10's customer service. seniorAge / superSeniorAge: from these ages
     * (on today's date, by the profile's date of birth) a customer is SENIOR / SUPER_SENIOR.
     */
    public record Customer(String source, String baseUrl, String profilePath, int timeoutMs, int seniorAge,
                           int superSeniorAge) {
        public Customer {
            if (seniorAge <= 0) seniorAge = 60;
            if (superSeniorAge <= 0) superSeniorAge = 80;
        }
    }

    public record DevAuth(boolean enabled) {
    }

    public record Product(String baseUrl, String productsPath, String ratesPath,
                          String categoriesPath, int timeoutMs) {
    }

    public record Report(String pythonCommand, String scriptPath, String outputDir) {
    }
}

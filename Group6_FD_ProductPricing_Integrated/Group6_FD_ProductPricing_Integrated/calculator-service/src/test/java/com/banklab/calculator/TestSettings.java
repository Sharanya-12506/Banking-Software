package com.banklab.calculator;

import com.banklab.calculator.config.CalculatorProperties;

/** Settings used by the unit tests (no Spring context, no product-service needed). */
public final class TestSettings {

    public static final String SECRET = "test-only-placeholder-not-a-real-secret-0123456789";

    private TestSettings() {
    }

    /** Built-in rates (LOCAL), categories from the logged-in user (PROFILE); extras stack with no limit. */
    public static CalculatorProperties local(String categorySource) {
        return new CalculatorProperties(
                new CalculatorProperties.Rates("LOCAL"),
                new CalculatorProperties.Jwt(SECRET, false, 36000),
                new CalculatorProperties.Categories(categorySource),
                new CalculatorProperties.Customer("DEV", "http://localhost:8080", "/api/customer/profile", 3000, 60, 80),
                new CalculatorProperties.DevAuth(true),
                new CalculatorProperties.Product("http://localhost:8083", "/products",
                        "/api/product-rate", "/api/customer-category", 3000),
                new CalculatorProperties.Report("python", "scripts/generate_fd_report.py", "reports"));
    }
}

package com.banklab.fdservice.support;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.util.StringUtils;

import com.banklab.fdservice.client.CategoryDetails;
import com.banklab.fdservice.client.ProductDetails;
import com.banklab.fdservice.client.ProductPricingClient;
import com.banklab.fdservice.client.ProductPricingClientException;
import com.banklab.fdservice.client.RateDetails;

/**
 * In-memory Product &amp; Pricing service for the integration tests, so they don't
 * need product-service running. FD-REG / FD-SR are INR products and FD-JPY is a
 * zero-decimal fixture; any other code is synthesized as an INR product. Every
 * rate is 6.50%, in effect from 2000-01-01 with no expiry, for any product,
 * category, tenure and amount.
 */
public class FakeProductPricingClient implements ProductPricingClient {

    /** Imported by {@link FdIntegrationTestSupport}; replaces the real REST client. */
    @TestConfiguration
    public static class Config {
        @Bean
        @Primary
        ProductPricingClient fakeProductPricingClient() {
            return new FakeProductPricingClient();
        }
    }

    private static final Map<String, ProductDetails> KNOWN_PRODUCTS = Map.of(
            "FD-REG", new ProductDetails(
                    "FD-REG", "Regular Fixed Deposit", "INR", "QUARTERLY", "QUARTERLY", "PAYOUT", "COMPOUND"),
            "FD-SR", new ProductDetails(
                    "FD-SR", "Senior Citizen Fixed Deposit", "INR", "QUARTERLY", "MONTHLY", "PAYOUT", "SIMPLE"),
            "FD-JPY", new ProductDetails(
                    "FD-JPY", "Yen Fixed Deposit", "JPY", "QUARTERLY", "QUARTERLY", "PAYOUT", "COMPOUND"));

    /** Fee rows per product code; none by default, so withdrawals use the configured penalty. */
    private final Map<String, java.util.List<com.banklab.fdservice.client.ProductFee>> fees =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** Gives {@code productCode} these fee rows (tests of product-specific penalties). */
    public void setFees(String productCode, java.util.List<com.banklab.fdservice.client.ProductFee> rows) {
        fees.put(productCode, rows);
    }

    public void clearFees() {
        fees.clear();
    }

    @Override
    public java.util.List<com.banklab.fdservice.client.ProductFee> getFees(String productCode, LocalDate asOf) {
        return fees.getOrDefault(productCode, java.util.List.of());
    }

    @Override
    public ProductDetails getProduct(String productCode) {
        if (!StringUtils.hasText(productCode)) {
            throw new ProductPricingClientException(
                    "Product not found for productCode=" + productCode, ProductPricingClientException.Reason.NOT_FOUND);
        }
        ProductDetails known = KNOWN_PRODUCTS.get(productCode);
        if (known != null) {
            return known;
        }
        return new ProductDetails(productCode, "Product " + productCode, "INR", "QUARTERLY", "QUARTERLY", "PAYOUT",
                "COMPOUND");
    }

    @Override
    public Optional<RateDetails> getRate(String rateId) {
        if (!StringUtils.hasText(rateId)) {
            return Optional.empty();
        }
        return Optional.of(new RateDetails(
                rateId, null, null, new BigDecimal("6.50"), LocalDate.of(2000, 1, 1), null));
    }

    /** Every product's GENERAL rate is 6.50% with no category extras. */
    @Override
    public com.banklab.fdservice.client.StackedRate getStackedRate(String productCode, java.util.List<String> categoryCodes,
            BigDecimal amount, int tenureMonths, LocalDate asOf) {
        BigDecimal rate = new BigDecimal("6.50");
        return new com.banklab.fdservice.client.StackedRate(productCode + "-GEN", rate, Map.of(), rate, null, false, rate);
    }

    @Override
    public Optional<CategoryDetails> getCategory(String categoryCode) {
        if (!StringUtils.hasText(categoryCode)) {
            return Optional.empty();
        }
        return Optional.of(new CategoryDetails(categoryCode, "Category " + categoryCode));
    }
}

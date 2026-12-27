package com.banklab.fdservice.client;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

/**
 * Client for the Product & Pricing service (Group 2). fd_db has no DB-level
 * FK for productCode / rateId / categoryCd (separate database — ERD principle P2),
 * so account creation resolves these over REST and snapshots the result onto
 * FD_ACCOUNTS instead of joining live later.
 */
public interface ProductPricingClient {

    /**
     * Resolves a product by code. Required for account creation — throws if not found.
     */
    ProductDetails getProduct(String productCode);

    /**
     * Resolves a specific PRODUCT_RATE_MATRIX row by rateId. Empty if rateId is
     * absent from the request or not found by Group 2.
     */
    Optional<RateDetails> getRate(String rateId);

    /**
     * Resolves a customer category. Empty if categoryCd is absent from the request
     * or not found by Group 2 (open item — see justification doc §14).
     */
    Optional<CategoryDetails> getCategory(String categoryCode);

    /**
     * The FD rate for a customer's categories (product-service GET /products/{code}/fd-rate): the GENERAL row that
     * fits the tenure, amount and date plus every category extra the product prices, stacked, capped at MAX_RATE.
     * Throws {@link ProductPricingClientException} with reason NOT_FOUND when no rate fits or the product isn't open.
     */
    StackedRate getStackedRate(String productCode, java.util.List<String> categoryCodes, BigDecimal amount,
            int tenureMonths, LocalDate asOf);

    /**
     * The product's fee rows in effect on {@code asOf} (product-service GET /api/product-fee?PRODUCT_CODE&AS_OF),
     * e.g. its premature withdrawal penalty and charge. Empty if it has none. Throws
     * {@link ProductPricingClientException} if the service can't be reached or answers with an error.
     */
    java.util.List<ProductFee> getFees(String productCode, LocalDate asOf);
}

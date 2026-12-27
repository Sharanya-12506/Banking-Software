package com.banklab.fdservice.client;

import java.math.BigDecimal;
import java.util.Map;

/**
 * product-service's GET /products/{code}/fd-rate: the GENERAL row (baseRateId, baseRate) plus every applied category
 * extra, stacked and capped at the product's MAX_RATE. effectiveRate is the rate the FD is booked at.
 */
public record StackedRate(
        String baseRateId,
        BigDecimal baseRate,
        Map<String, BigDecimal> extras,
        BigDecimal uncappedRate,
        BigDecimal maxRate,
        boolean maxRateApplied,
        BigDecimal effectiveRate) {

    /** FDA_CATEGORY_CD: every applied category, comma-separated, or GENERAL when none applied. */
    public String categoryCodes() {
        return extras == null || extras.isEmpty() ? "GENERAL" : String.join(",", extras.keySet());
    }
}

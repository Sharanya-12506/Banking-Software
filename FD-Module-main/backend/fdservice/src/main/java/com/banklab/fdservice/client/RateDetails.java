package com.banklab.fdservice.client;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Projection of Group 2's PRODUCT_RATE_MATRIX row identified by rateId. The rate is
 * snapshotted onto FD_ACCOUNTS.FDA_INT_RT at booking; rateId itself is kept for
 * traceability back to the matrix row that produced it. A null limit, date or
 * category means "no restriction".
 */
public record RateDetails(
        String rateId,
        String productCode,
        Integer minTenureMonths,
        BigDecimal effectiveRate,
        LocalDate effectiveDate,
        LocalDate expiryDate,
        String categoryCode,
        Integer maxTenureMonths,
        BigDecimal minAmount,
        BigDecimal maxAmount) {

    /** A row open to every category, tenure above the minimum, and amount. */
    public RateDetails(String rateId, String productCode, Integer minTenureMonths, BigDecimal effectiveRate,
            LocalDate effectiveDate, LocalDate expiryDate) {
        this(rateId, productCode, minTenureMonths, effectiveRate, effectiveDate, expiryDate, null, null, null, null);
    }
}

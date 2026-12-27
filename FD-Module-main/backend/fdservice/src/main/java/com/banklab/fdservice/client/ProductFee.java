package com.banklab.fdservice.client;

import java.math.BigDecimal;

/**
 * One PRD_FEE row of a product (product-service GET /api/product-fee): a flat {@code feeAmount} or a
 * {@code feePercent}. A null {@code categoryCode} means the fee applies to every customer.
 */
public record ProductFee(
        String feeRateId,
        String categoryCode,
        String feeType,
        BigDecimal feeAmount,
        BigDecimal feePercent,
        String triggerEvent) {
}

package com.banklab.calculator.dto;

import java.math.BigDecimal;

/**
 * A deposit product from product-service (used only in Phase C when rates come from products).
 * currency is the product's ISO code (INR, JPY, KWD...): it sets the decimals of every amount.
 */
public record ProductInfo(
        String code,
        String name,
        String currency,
        BigDecimal minRate,
        BigDecimal maxRate,
        BigDecimal minAmount,
        BigDecimal maxAmount,
        String defaultCompoundingFrequency) {
}

package com.banklab.calculator.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * What the backend sends back after a calculation.
 * maturityAmount, effectiveRate and interestEarned are the three outputs
 * named in Lab L6 section 3.1; the rest explain HOW the result was reached.
 * categories / categoryAddOns are the extras actually applied (stacked, Super Senior replacing Senior);
 * appliedAddOn is their sum, and maxRateCapApplied says the product's MAX_RATE lowered the total.
 */
public record FdCalculationResponse(
        BigDecimal principal,
        int termValue,
        String termUnit,
        String interestType,
        String compoundingFrequency,
        String calculationMethod,
        String productCode,
        BigDecimal baseRate,
        List<String> categories,
        Map<String, BigDecimal> categoryAddOns,
        BigDecimal appliedAddOn,
        BigDecimal maxEffectiveRate,
        boolean maxRateCapApplied,
        BigDecimal effectiveRate,
        BigDecimal interestEarned,
        BigDecimal maturityAmount,
        BigDecimal apy,
        LocalDate startDate,
        LocalDate maturityDate,
        String currencyCode,
        String rateSource) {
}

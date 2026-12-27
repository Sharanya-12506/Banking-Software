package com.banklab.calculator.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The FD formulas (Lab L6 section 2, Lab L14 section 4). */
class FdMathTest {

    @Test
    void simpleInterest_12months_at_8_5_percent_gives_108500() {
        BigDecimal m = FdMath.simpleMaturity(new BigDecimal("100000"), new BigDecimal("8.5"),
                FdMath.yearsOf(12, "MONTHS"));
        assertEquals(new BigDecimal("108500.00"), m);
    }

    @Test
    void compoundQuarterly_12months_at_6_5_percent_gives_106660_16() {
        BigDecimal m = FdMath.compoundMaturity(new BigDecimal("100000"), new BigDecimal("6.5"),
                FdMath.yearsOf(12, "MONTHS"), 4);
        assertEquals(new BigDecimal("106660.16"), m);
    }

    @Test
    void compoundMonthly_24months_at_8_5_percent_gives_59229_74() {
        BigDecimal m = FdMath.compoundMaturity(new BigDecimal("50000"), new BigDecimal("8.5"),
                FdMath.yearsOf(24, "MONTHS"), 12);
        assertEquals(new BigDecimal("59229.74"), m);
    }

    @Test
    void annualPercentageYield_of_6_5_compounded_quarterly_is_6_66() {
        assertEquals(new BigDecimal("6.66"), FdMath.apy(new BigDecimal("6.5"), 4));
    }

    @Test
    void termInYears_for_days_months_and_years() {
        assertEquals(new BigDecimal("1"), FdMath.yearsOf(365, "DAYS").setScale(0, java.math.RoundingMode.HALF_UP));
        assertEquals(new BigDecimal("1"), FdMath.yearsOf(12, "MONTHS").setScale(0, java.math.RoundingMode.HALF_UP));
        assertEquals(new BigDecimal("3"), FdMath.yearsOf(3, "YEARS"));
    }

    @Test
    void maturityDate_adds_months_and_days() {
        LocalDate start = LocalDate.of(2026, 1, 31);
        assertEquals(LocalDate.of(2027, 1, 31), FdMath.maturityDate(start, 12, "MONTHS"));
        assertEquals(LocalDate.of(2026, 2, 10), FdMath.maturityDate(start, 10, "DAYS"));
    }

    @Test
    void tenureInWholeMonths_is_used_for_product_rate_bands() {
        assertEquals(12, FdMath.tenureMonthsOf(12, "MONTHS"));
        assertEquals(24, FdMath.tenureMonthsOf(2, "YEARS"));
        assertEquals(0, FdMath.tenureMonthsOf(20, "DAYS"));
    }

    @Test
    void reportTermUsesLabStyle_12M() {
        assertEquals("12M", FdMath.termText(12, "MONTHS"));
        assertEquals("400D", FdMath.termText(400, "DAYS"));
        assertEquals("5Y", FdMath.termText(5, "YEARS"));
    }

    @Test
    void periodsPerYear_match_the_frequency() {
        assertEquals(12, FdMath.periodsPerYear("MONTHLY"));
        assertEquals(4, FdMath.periodsPerYear("QUARTERLY"));
        assertEquals(2, FdMath.periodsPerYear("HALF_YEARLY"));
        assertEquals(1, FdMath.periodsPerYear("ANNUALLY"));
    }
}

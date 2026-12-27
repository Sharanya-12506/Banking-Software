package com.banklab.calculator.service;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;

/**
 * The FD formulas from Lab L6 section 2 and Lab L14 section 4. No Spring here, so it is easy to test.
 *
 *   Simple:    M = P + (P x r x t / 100)
 *   Compound:  M = P x (1 + r / (100 x n)) ^ (n x t)     n = periods per year
 *
 * t is the term in years: months / 12, days / 365, years.
 */
public final class FdMath {

    private static final MathContext MC = MathContext.DECIMAL128;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private FdMath() {
    }

    /** Periods per year for a compounding frequency; null means no compounding. */
    public static int periodsPerYear(String compoundingFrequency) {
        return switch (compoundingFrequency) {
            case "MONTHLY" -> 12;
            case "QUARTERLY" -> 4;
            case "HALF_YEARLY" -> 2;
            case "ANNUALLY" -> 1;
            default -> throw new IllegalArgumentException("Unknown compounding frequency: " + compoundingFrequency);
        };
    }

    public static BigDecimal yearsOf(int value, String unit) {
        return switch (unit) {
            case "DAYS" -> BigDecimal.valueOf(value).divide(BigDecimal.valueOf(365), MC);
            case "MONTHS" -> BigDecimal.valueOf(value).divide(BigDecimal.valueOf(12), MC);
            case "YEARS" -> BigDecimal.valueOf(value);
            default -> throw new IllegalArgumentException("Unknown term unit: " + unit);
        };
    }

    /** Whole months used to match product rate bands (MIN/MAX_TENURE_MONTHS). */
    public static int tenureMonthsOf(int value, String unit) {
        return switch (unit) {
            case "DAYS" -> value / 30;
            case "MONTHS" -> value;
            case "YEARS" -> value * 12;
            default -> throw new IllegalArgumentException("Unknown term unit: " + unit);
        };
    }

    public static BigDecimal simpleMaturity(BigDecimal principal, BigDecimal ratePercent, BigDecimal years) {
        return simpleMaturity(principal, ratePercent, years, 2);
    }

    /** @param decimals the currency's minor-unit digits (INR 2, JPY 0, KWD 3) */
    public static BigDecimal simpleMaturity(BigDecimal principal, BigDecimal ratePercent, BigDecimal years,
                                            int decimals) {
        BigDecimal interest = principal.multiply(ratePercent, MC).multiply(years, MC).divide(HUNDRED, MC);
        return principal.add(interest).setScale(decimals, RoundingMode.HALF_UP);
    }

    public static BigDecimal compoundMaturity(BigDecimal principal, BigDecimal ratePercent,
                                              BigDecimal years, int periodsPerYear) {
        return compoundMaturity(principal, ratePercent, years, periodsPerYear, 2);
    }

    /** @param decimals the currency's minor-unit digits (INR 2, JPY 0, KWD 3) */
    public static BigDecimal compoundMaturity(BigDecimal principal, BigDecimal ratePercent,
                                              BigDecimal years, int periodsPerYear, int decimals) {
        double base = 1.0 + ratePercent.doubleValue() / (100.0 * periodsPerYear);
        double exponent = periodsPerYear * years.doubleValue();
        double factor = Math.pow(base, exponent);
        return principal.multiply(BigDecimal.valueOf(factor)).setScale(decimals, RoundingMode.HALF_UP);
    }

    /** Annual percentage yield in percent, e.g. 6.66 for 6.5% compounded quarterly. */
    public static BigDecimal apy(BigDecimal ratePercent, int periodsPerYear) {
        double base = 1.0 + ratePercent.doubleValue() / (100.0 * periodsPerYear);
        double apy = (Math.pow(base, periodsPerYear) - 1.0) * 100.0;
        return BigDecimal.valueOf(apy).setScale(2, RoundingMode.HALF_UP);
    }

    public static LocalDate maturityDate(LocalDate start, int value, String unit) {
        return switch (unit) {
            case "DAYS" -> start.plusDays(value);
            case "MONTHS" -> start.plusMonths(value);
            case "YEARS" -> start.plusYears(value);
            default -> throw new IllegalArgumentException("Unknown term unit: " + unit);
        };
    }

    /** Short form used in the CSV report (Lab L11 shows "12M"). */
    public static String termText(int value, String unit) {
        return value + switch (unit) {
            case "DAYS" -> "D";
            case "MONTHS" -> "M";
            case "YEARS" -> "Y";
            default -> "?";
        };
    }
}

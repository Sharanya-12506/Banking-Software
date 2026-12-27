package com.banklab.fdservice.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.banklab.fdservice.client.ProductFee;
import com.banklab.fdservice.client.ProductPricingClient;
import com.banklab.fdservice.dto.AccountStatus;

import lombok.extern.slf4j.Slf4j;

/**
 * Business rules for closing an FD before maturity (lab manual L15).
 *
 * Penalty model, per the lab manual's applyPenalty(): a product-specific percentage of
 * the interest earned up to the withdrawal date plus an optional flat withdrawal charge
 * (e.g. 1% + Rs 200). Both come from the product's fees in Product &amp; Pricing on the
 * withdrawal date: the PREMATURE_PENALTY percents and the WITHDRAWAL_CHARGE amounts that
 * apply to every customer. If the product has neither, or the service can't be reached,
 * {@code fd.premature-withdrawal.penalty-pct} and {@code .flat-fee} are used instead.
 * Lifetime interest includes SIMPLE interest already paid out; its penalty can reduce
 * principal. There is no minimum holding period.
 */
@Slf4j
@Component
public class PrematureWithdrawalPolicy {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    static final String PENALTY_FEE = "PREMATURE_PENALTY";
    static final String CHARGE_FEE = "WITHDRAWAL_CHARGE";

    /** What the penalty is made of, and where it came from ({@link #PRODUCT_FEES} or {@link #CONFIG_FALLBACK}). */
    public record PenaltyTerms(BigDecimal percentOfInterest, BigDecimal flatCharge, String source) {
    }

    public static final String PRODUCT_FEES = "product-fees";
    public static final String CONFIG_FALLBACK = "config-fallback";

    private final PenaltyTerms fallback;
    private final ProductPricingClient products;

    public PrematureWithdrawalPolicy(
            @Value("${fd.premature-withdrawal.penalty-pct}") BigDecimal penaltyPct,
            @Value("${fd.premature-withdrawal.flat-fee}") BigDecimal flatFee,
            ProductPricingClient products) {
        if (penaltyPct == null || penaltyPct.signum() < 0 || flatFee == null || flatFee.signum() < 0) {
            throw new IllegalArgumentException("Premature withdrawal penalty settings must be zero or positive");
        }
        this.fallback = new PenaltyTerms(penaltyPct, flatFee, CONFIG_FALLBACK);
        this.products = products;
    }

    /** The configured penalty, used when the product has no penalty fees of its own. */
    public PenaltyTerms fallbackTerms() {
        return fallback;
    }

    /**
     * The penalty terms of {@code productCode} on {@code date}: the sum of its PREMATURE_PENALTY
     * percents and of its WITHDRAWAL_CHARGE amounts (rows for every customer only). Falls back to
     * the configured terms when it has neither row or Product &amp; Pricing can't be read.
     */
    public PenaltyTerms termsFor(String productCode, LocalDate date) {
        List<ProductFee> fees;
        try {
            fees = products.getFees(productCode, date);
        } catch (RuntimeException e) {
            log.warn("Premature withdrawal penalty for {} on {}: product fees unavailable ({}); using {}",
                    productCode, date, e.getMessage(), CONFIG_FALLBACK);
            return fallback;
        }
        List<ProductFee> applicable = fees.stream()
                .filter(f -> f.categoryCode() == null)
                .filter(f -> (PENALTY_FEE.equals(f.feeType()) && f.feePercent() != null)
                        || (CHARGE_FEE.equals(f.feeType()) && f.feeAmount() != null))
                .toList();
        if (applicable.isEmpty()) {
            log.info("Premature withdrawal penalty for {} on {}: no penalty fees on the product; using {}",
                    productCode, date, CONFIG_FALLBACK);
            return fallback;
        }
        BigDecimal percent = applicable.stream().filter(f -> PENALTY_FEE.equals(f.feeType()))
                .map(ProductFee::feePercent).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal flat = applicable.stream().filter(f -> CHARGE_FEE.equals(f.feeType()))
                .map(ProductFee::feeAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        log.info("Premature withdrawal penalty for {} on {}: {}% of interest + {} flat, from {}",
                productCode, date, percent.toPlainString(), flat.toPlainString(), PRODUCT_FEES);
        return new PenaltyTerms(percent, flat, PRODUCT_FEES);
    }

    /**
     * Rejects the withdrawal unless the account is ACTIVE and the withdrawal date is on
     * or after the value date and strictly before maturity (on/after maturity it's a
     * maturity closure, not a premature one).
     */
    public void validateEligibility(String status, LocalDate valueDate, LocalDate maturityDate,
            LocalDate withdrawalDate) {
        if (!AccountStatus.ACTIVE.name().equals(status)) {
            throw new AccountNotWithdrawableException(AccountNotWithdrawableException.ACCOUNT_NOT_ACTIVE,
                    "Account is " + status + "; only ACTIVE accounts can be withdrawn");
        }
        if (withdrawalDate.isBefore(valueDate)) {
            throw new AccountNotWithdrawableException(AccountNotWithdrawableException.BEFORE_VALUE_DATE,
                    "Withdrawal date " + withdrawalDate + " is before the value date " + valueDate);
        }
        if (!withdrawalDate.isBefore(maturityDate)) {
            throw new AccountNotWithdrawableException(AccountNotWithdrawableException.ACCOUNT_MATURED,
                    "Account matured on " + maturityDate + "; it is closed by maturity processing, not withdrawal");
        }
    }

    /**
     * Penalty = interestEarned × pct/100 + flat charge, rounded to currency decimals and
     * capped at the balance so the payout never goes negative.
     */
    public BigDecimal penalty(BigDecimal interestEarned, BigDecimal balance, int currencyDecimals, PenaltyTerms terms) {
        BigDecimal onInterest = interestEarned.max(BigDecimal.ZERO).multiply(terms.percentOfInterest())
                .divide(HUNDRED);
        BigDecimal total = onInterest.add(terms.flatCharge()).setScale(currencyDecimals, RoundingMode.HALF_UP);
        return total.min(balance.setScale(currencyDecimals, RoundingMode.HALF_UP));
    }
}

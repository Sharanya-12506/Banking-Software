package com.banklab.fdservice.service;

import static com.banklab.fdservice.service.InterestCalculatorTest.date;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.banklab.fdservice.client.ProductFee;
import com.banklab.fdservice.client.ProductPricingClient;
import com.banklab.fdservice.client.ProductPricingClientException;
import com.banklab.fdservice.client.UpstreamServiceException.Reason;
import com.banklab.fdservice.service.PrematureWithdrawalPolicy.PenaltyTerms;

/**
 * Unit tests for premature withdrawal rules (lab manual L15 §4 and §8).
 */
class PrematureWithdrawalPolicyTest {

    private final ProductPricingClient products = mock(ProductPricingClient.class);
    private final PrematureWithdrawalPolicy onePercent = new PrematureWithdrawalPolicy(new BigDecimal("1.00"),
            BigDecimal.ZERO, products);

    private static PenaltyTerms terms(String pct, String flat) {
        return new PenaltyTerms(new BigDecimal(pct), new BigDecimal(flat), "test");
    }

    private static ProductFee fee(String type, String category, String amount, String percent) {
        return new ProductFee(type + "-" + category, category, type, amount == null ? null : new BigDecimal(amount),
                percent == null ? null : new BigDecimal(percent), "PREMATURE_WITHDRAWAL");
    }

    @Test
    void penaltyIsThePercentOfInterestEarned() {
        assertThat(onePercent.penalty(new BigDecimal("3525.06"), new BigDecimal("103525.06"), 2, terms("1.00", "0")))
                .isEqualByComparingTo("35.25");
    }

    @Test
    void flatWithdrawalChargeIsAddedOnTop() {
        assertThat(onePercent.penalty(new BigDecimal("3525.06"), new BigDecimal("103525.06"), 2, terms("1.00", "200")))
                .isEqualByComparingTo("235.25");
        assertThat(onePercent.penalty(BigDecimal.ZERO, new BigDecimal("50000.00"), 2, terms("1.00", "200")))
                .isEqualByComparingTo("200.00");
    }

    @Test
    void penaltyNeverExceedsTheBalance() {
        assertThat(onePercent.penalty(new BigDecimal("100.00"), new BigDecimal("300.00"), 2, terms("50", "500")))
                .isEqualByComparingTo("300.00");
    }

    @Test
    void roundsOnceAfterAddingFlatFee() {
        assertThat(onePercent.penalty(new BigDecimal("0.40"), BigDecimal.TEN, 2, terms("1", "0.004")))
                .isEqualByComparingTo("0.01");
    }

    @Test
    void roundsToZeroDecimalCurrencyAndIgnoresNegativeInterest() {
        PenaltyTerms config = onePercent.fallbackTerms();
        assertThat(onePercent.penalty(new BigDecimal("3552"), new BigDecimal("100000"), 0, config))
                .isEqualByComparingTo("36");
        assertThat(onePercent.penalty(new BigDecimal("-1"), BigDecimal.TEN, 2, config)).isZero();
        assertThat(onePercent.penalty(BigDecimal.TEN, BigDecimal.ZERO, 2, config)).isZero();
    }

    @Test
    void termsComeFromTheProductsPenaltyAndChargeFeesForEveryCustomer() {
        when(products.getFees("FDLAB1", date("2026-07-01"))).thenReturn(List.of(
                fee("PREMATURE_PENALTY", null, null, "1.00"),
                fee("WITHDRAWAL_CHARGE", null, "200.00", null),
                fee("TDS", null, null, "10.00"),                            // not a withdrawal fee
                fee("PREMATURE_PENALTY", "SENIOR_CITIZEN", null, "5.00"))); // not for every customer

        PenaltyTerms terms = onePercent.termsFor("FDLAB1", date("2026-07-01"));

        assertThat(terms.source()).isEqualTo(PrematureWithdrawalPolicy.PRODUCT_FEES);
        assertThat(terms.percentOfInterest()).isEqualByComparingTo("1.00");
        assertThat(terms.flatCharge()).isEqualByComparingTo("200.00");
        // lab manual L15: 1% of the interest earned plus Rs 200
        assertThat(onePercent.penalty(new BigDecimal("3276.41"), new BigDecimal("103276.41"), 2, terms))
                .isEqualByComparingTo("232.76");
    }

    @Test
    void severalPenaltyRowsAddUpAndAProductWithOnlyAPercentHasNoFlatCharge() {
        when(products.getFees("FD_BT", date("2026-07-01"))).thenReturn(List.of(
                fee("PREMATURE_PENALTY", null, null, "1.00"), fee("PREMATURE_PENALTY", null, null, "0.50")));

        PenaltyTerms terms = onePercent.termsFor("FD_BT", date("2026-07-01"));

        assertThat(terms.percentOfInterest()).isEqualByComparingTo("1.50");
        assertThat(terms.flatCharge()).isZero();
        assertThat(terms.source()).isEqualTo(PrematureWithdrawalPolicy.PRODUCT_FEES);
    }

    @Test
    void aProductWithoutPenaltyFeesUsesTheConfiguredPenalty() {
        when(products.getFees("ZZTEST1", date("2026-07-01"))).thenReturn(List.of(fee("TDS", null, null, "10.00")));

        assertThat(onePercent.termsFor("ZZTEST1", date("2026-07-01"))).isEqualTo(onePercent.fallbackTerms());
        assertThat(onePercent.fallbackTerms().source()).isEqualTo(PrematureWithdrawalPolicy.CONFIG_FALLBACK);
        assertThat(onePercent.fallbackTerms().percentOfInterest()).isEqualByComparingTo("1.00");
    }

    @Test
    void productServiceUnreachableUsesTheConfiguredPenalty() {
        when(products.getFees("FDLAB1", date("2026-07-01")))
                .thenThrow(new ProductPricingClientException("unreachable", Reason.UPSTREAM_ERROR));

        assertThat(onePercent.termsFor("FDLAB1", date("2026-07-01"))).isEqualTo(onePercent.fallbackTerms());
    }

    @Test
    void nullSettingsAreRejected() {
        assertThatThrownBy(() -> new PrematureWithdrawalPolicy(null, BigDecimal.ZERO, products))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PrematureWithdrawalPolicy(BigDecimal.ONE, null, products))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void negativeSettingsAreRejected() {
        assertThatThrownBy(() -> new PrematureWithdrawalPolicy(new BigDecimal("-1"), BigDecimal.ZERO, products))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PrematureWithdrawalPolicy(BigDecimal.ONE, new BigDecimal("-5"), products))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void activeAccountBetweenValueDateAndMaturityIsWithdrawable() {
        assertThatCode(() -> onePercent.validateEligibility("ACTIVE", date("2026-01-01"), date("2027-01-01"),
                date("2026-07-16"))).doesNotThrowAnyException();
        assertThatCode(() -> onePercent.validateEligibility("ACTIVE", date("2026-01-01"), date("2027-01-01"),
                date("2026-01-01"))).doesNotThrowAnyException();
    }

    @Test
    void closedAccountIsNotWithdrawable() {
        assertThatThrownBy(() -> onePercent.validateEligibility("CLOSED", date("2026-01-01"), date("2027-01-01"),
                date("2026-07-16")))
                .isInstanceOf(AccountNotWithdrawableException.class)
                .extracting("code").isEqualTo(AccountNotWithdrawableException.ACCOUNT_NOT_ACTIVE);
    }

    @Test
    void withdrawalBeforeTheValueDateIsRejected() {
        assertThatThrownBy(() -> onePercent.validateEligibility("ACTIVE", date("2026-01-10"), date("2027-01-10"),
                date("2026-01-09")))
                .isInstanceOf(AccountNotWithdrawableException.class)
                .extracting("code").isEqualTo(AccountNotWithdrawableException.BEFORE_VALUE_DATE);
    }

    @Test
    void onOrAfterMaturityItIsMaturityProcessingNotPrematureWithdrawal() {
        assertThatThrownBy(() -> onePercent.validateEligibility("ACTIVE", date("2026-01-01"), date("2027-01-01"),
                date("2027-01-01")))
                .isInstanceOf(AccountNotWithdrawableException.class)
                .extracting("code").isEqualTo(AccountNotWithdrawableException.ACCOUNT_MATURED);
    }
}

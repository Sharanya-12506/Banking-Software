package com.banklab.fdservice.integration;


import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.banklab.fdservice.client.ProductFee;
import com.banklab.fdservice.client.ProductPricingClient;
import com.banklab.fdservice.entity.FdTransaction;
import com.banklab.fdservice.support.FakeProductPricingClient;
import com.banklab.fdservice.support.FdIntegrationTestSupport;

/**
 * The premature withdrawal penalty comes from the product's fees in Product &amp; Pricing (lab manual L15:
 * 1% of the interest earned + Rs 200), the same for the quote and the withdrawal itself.
 */
@org.springframework.security.test.context.support.WithMockUser(roles = "ADMIN")
class PrematureWithdrawalProductFeeIntegrationTest extends FdIntegrationTestSupport {

    @Autowired ProductPricingClient products;

    private FakeProductPricingClient fake() {
        return (FakeProductPricingClient) products;
    }

    @AfterEach
    void noFees() {
        fake().clearFees();
    }

    @Test
    void quoteAndWithdrawalChargeTheProductsPercentOfInterestPlusItsFlatCharge() throws Exception {
        fake().setFees("FD-REG", List.of(
                new ProductFee("FD-REG-PEN", null, "PREMATURE_PENALTY", null, new BigDecimal("1.00"), "PREMATURE_WITHDRAWAL"),
                new ProductFee("FD-REG-WDC", null, "WITHDRAWAL_CHARGE", new BigDecimal("200.00"), null, "PREMATURE_WITHDRAWAL"),
                new ProductFee("FD-REG-TDS", null, "TDS", null, new BigDecimal("10.00"), "INTEREST_CREDIT")));
        businessClock.setBusinessDate(java.time.LocalDate.parse("2026-01-01"));
        UUID id = createAccount(accountJson("100000", 12, "RATE-12M", "COMPOUND", "QUARTERLY", "ON_MATURITY"));
        businessClock.setBusinessDate(java.time.LocalDate.parse("2026-07-16"));

        // interest earned 3525.06 (as in PrematureWithdrawalQuoteIntegrationTest): 1% = 35.25, + 200 = 235.25
        String quote = mockMvc.perform(post("/fd-accounts/{id}/withdrawal-quote", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.interestEarned").value(3525.06))
                .andExpect(jsonPath("$.penaltyApplied").value(235.25))
                .andExpect(jsonPath("$.withdrawalAmount").value(103289.81))
                .andReturn().getResponse().getContentAsString();
        withdraw(id, "{\"remarks\":\"Customer request\",\"expectedQuote\":" + quote + "}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.penaltyApplied").value(235.25))
                .andExpect(jsonPath("$.withdrawalAmount").value(103289.81));

        FdTransaction penalty = transactions(id).stream().filter(t -> "PENALTY".equals(t.getTxnTyp())).findFirst()
                .orElseThrow();
        assertThat(penalty.getAmt()).isEqualByComparingTo("235.25");
        assertLedgerReconciles();
    }

    @Test
    void aProductWithNoPenaltyFeesKeepsTheConfiguredOnePercent() throws Exception {
        fake().setFees("FD-REG", List.of(
                new ProductFee("FD-REG-TDS", null, "TDS", null, new BigDecimal("10.00"), "INTEREST_CREDIT")));
        businessClock.setBusinessDate(java.time.LocalDate.parse("2026-01-01"));
        UUID id = createAccount(accountJson("100000", 12, "RATE-12M", "COMPOUND", "QUARTERLY", "ON_MATURITY"));
        businessClock.setBusinessDate(java.time.LocalDate.parse("2026-07-16"));

        mockMvc.perform(post("/fd-accounts/{id}/withdrawal-quote", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.penaltyApplied").value(35.25));
    }
}

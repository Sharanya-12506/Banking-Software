package com.banklab.fdservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.math.BigDecimal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.banklab.fdservice.repository.FdGlAccountRepository;

/**
 * Unit tests for the GL balance sign convention used on FDGL_CURRENT_BAL, and for the
 * per-currency GL codes.
 */
class GlAccountServiceTest {

    private static final BigDecimal AMOUNT = new BigDecimal("100.00");

    private GlAccountService service;

    @BeforeEach
    void setUp() {
        service = new GlAccountService(mock(FdGlAccountRepository.class));
        ReflectionTestUtils.setField(service, "depositLiabilityCd", "FD_DEP_LIAB");
        ReflectionTestUtils.setField(service, "interestExpenseCd", "FD_INT_EXP");
        ReflectionTestUtils.setField(service, "interestPayableCd", "FD_INT_PAYABLE");
        ReflectionTestUtils.setField(service, "settlementCd", "FD_SETTLEMENT");
        ReflectionTestUtils.setField(service, "penaltyIncomeCd", "FD_PENALTY_INC");
        ReflectionTestUtils.setField(service, "glCurrency", "INR");
    }

    /**
     * The whole point of keeping the bare code for the base currency: every INR posting made
     * before the per-currency split keeps landing on exactly the same row afterwards.
     */
    @Test
    void baseCurrencyKeepsTheBareCodeSoExistingBalancesDoNotMove() {
        assertThat(service.depositLiabilityCd("INR")).isEqualTo(service.depositLiabilityCd());
        assertThat(service.interestExpenseCd("INR")).isEqualTo(service.interestExpenseCd());
        assertThat(service.interestPayableCd("INR")).isEqualTo(service.interestPayableCd());
        assertThat(service.settlementCd("INR")).isEqualTo(service.settlementCd());
        assertThat(service.penaltyIncomeCd("INR")).isEqualTo(service.penaltyIncomeCd());
        assertThat(service.depositLiabilityCd("INR")).isEqualTo("FD_DEP_LIAB");
    }

    @Test
    void caseAndWhitespaceStillCountAsTheBaseCurrency() {
        assertThat(service.depositLiabilityCd(" inr ")).isEqualTo("FD_DEP_LIAB");
        assertThat(service.depositLiabilityCd(null)).isEqualTo("FD_DEP_LIAB");
        assertThat(service.depositLiabilityCd("")).isEqualTo("FD_DEP_LIAB");
    }

    @Test
    void everyOtherCurrencyGetsItsOwnCodeThatFitsFdglCd() {
        assertThat(service.depositLiabilityCd("JPY")).isEqualTo("FD_DEP_LIAB_JPY");
        assertThat(service.interestPayableCd("KWD")).isEqualTo("FD_INT_PAYABLE_KWD");
        assertThat(service.penaltyIncomeCd("kwd")).isEqualTo("FD_PENALTY_INC_KWD");
        // FDGL_CD is VARCHAR(20)
        assertThat("FD_INT_PAYABLE_KWD".length()).isLessThanOrEqualTo(20);
        assertThat("FD_PENALTY_INC_KWD".length()).isLessThanOrEqualTo(20);
    }

    @Test
    void debitsRaiseAssetAndExpenseBalancesAndCreditsLowerThem() {
        assertThat(GlAccountService.signedEffect("ASSET", true, AMOUNT)).isEqualByComparingTo("100.00");
        assertThat(GlAccountService.signedEffect("ASSET", false, AMOUNT)).isEqualByComparingTo("-100.00");
        assertThat(GlAccountService.signedEffect("EXPENSE", true, AMOUNT)).isEqualByComparingTo("100.00");
        assertThat(GlAccountService.signedEffect("EXPENSE", false, AMOUNT)).isEqualByComparingTo("-100.00");
    }

    @Test
    void creditsRaiseLiabilityAndIncomeBalancesAndDebitsLowerThem() {
        assertThat(GlAccountService.signedEffect("LIABILITY", false, AMOUNT)).isEqualByComparingTo("100.00");
        assertThat(GlAccountService.signedEffect("LIABILITY", true, AMOUNT)).isEqualByComparingTo("-100.00");
        assertThat(GlAccountService.signedEffect("INCOME", false, AMOUNT)).isEqualByComparingTo("100.00");
        assertThat(GlAccountService.signedEffect("INCOME", true, AMOUNT)).isEqualByComparingTo("-100.00");
    }
}

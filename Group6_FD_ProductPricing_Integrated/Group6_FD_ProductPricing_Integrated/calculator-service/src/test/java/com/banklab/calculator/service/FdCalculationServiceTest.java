package com.banklab.calculator.service;

import com.banklab.calculator.TestSettings;
import com.banklab.calculator.auth.DevUserStore;
import com.banklab.calculator.dto.FdCalculationRequest;
import com.banklab.calculator.dto.FdCalculationResponse;
import com.banklab.calculator.dto.Term;
import com.banklab.calculator.exception.CalculationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The lab's worked examples (Lab L11 table) and the input rules, using the built-in rate table.
 */
class FdCalculationServiceTest {

    private FdCalculationService profileCalc;
    private FdCalculationService requestCalc;

    @BeforeEach
    void setUp() {
        DevUserStore users = new DevUserStore();
        profileCalc = build("PROFILE", users);
        requestCalc = build("REQUEST", users);
    }

    private static FdCalculationService build(String categorySource, DevUserStore users) {
        var props = TestSettings.local(categorySource);
        var products = new ProductClient(props);
        return new FdCalculationService(props, products, new CustomerProfileService(props, users));
    }

    private static FdCalculationRequest request(String principal, int value, String unit, String baseRate,
                                                List<String> categories, String interestType) {
        FdCalculationRequest r = new FdCalculationRequest();
        r.setPrincipal(new BigDecimal(principal));
        r.setTerm(new Term(value, unit));
        r.setBaseRate(baseRate == null ? null : new BigDecimal(baseRate));
        r.setCategories(categories);
        r.setInterestType(interestType);
        return r;
    }

    @Test
    void alice_senior_and_employee_gets_8_5_percent_and_108500_simple() {
        FdCalculationResponse res = requestCalc.calculate(
                request("100000", 12, "MONTHS", "6.5", List.of("SENIOR", "EMPLOYEE"), "SIMPLE"), "alice123", "t");
        assertEquals(new BigDecimal("2.00"), res.appliedAddOn());
        assertEquals(new BigDecimal("8.50"), res.effectiveRate());
        assertEquals(new BigDecimal("108500.00"), res.maturityAmount());
        assertEquals(new BigDecimal("8500.00"), res.interestEarned());
        assertEquals("SIMPLE", res.calculationMethod());
        assertEquals("LOCAL", res.rateSource());
    }

    @Test
    void extras_stack_with_no_2_percent_limit() {
        FdCalculationResponse res = requestCalc.calculate(
                request("100000", 12, "MONTHS", "6.5", List.of("EMPLOYEE", "WOMEN", "SUPER_SENIOR"), "SIMPLE"), "ravi", "t");
        assertEquals(new BigDecimal("2.60"), res.appliedAddOn()); // 1.00 + 0.10 + 1.50
        assertFalse(res.maxRateCapApplied());
        assertEquals(new BigDecimal("9.10"), res.effectiveRate());
        assertEquals(new BigDecimal("109100.00"), res.maturityAmount());
    }

    @Test
    void ticked_categories_must_make_sense_together() {
        for (List<String> bad : List.of(List.of("SENIOR", "SUPER_SENIOR"), List.of("EMPLOYEE", "MILITARY"),
                List.of("EMPLOYEE", "PREMIUM_USER"), List.of("GENERAL", "WOMEN"))) {
            CalculationException ex = assertThrows(CalculationException.class, () -> requestCalc.calculate(
                    request("100000", 12, "MONTHS", "6.5", bad, "SIMPLE"), null, ""));
            assertEquals("INVALID_CATEGORY_COMBINATION", ex.getCode());
        }
        // real combinations still work: a woman who is a super senior citizen and in the military
        FdCalculationResponse res = requestCalc.calculate(
                request("100000", 12, "MONTHS", "6.5", List.of("WOMEN", "SUPER_SENIOR", "MILITARY"), "SIMPLE"), null, "");
        assertEquals(new BigDecimal("8.35"), res.effectiveRate()); // 6.50 + 0.10 + 1.50 + 0.25
    }

    @Test
    void bob_general_compound_quarterly_gives_106660_16_and_apy_6_66() {
        FdCalculationResponse res = requestCalc.calculate(
                request("100000", 12, "MONTHS", "6.5", List.of("GENERAL"), "COMPOUND"), "bob", "t");
        assertEquals(new BigDecimal("106660.16"), res.maturityAmount());
        assertEquals(new BigDecimal("6.66"), res.apy());
        assertEquals("COMPOUND_QUARTERLY", res.calculationMethod());
        assertEquals("QUARTERLY", res.compoundingFrequency());
    }

    @Test
    void alice_50000_for_24_months_compound_monthly_gives_59229_74() {
        FdCalculationRequest r = request("50000", 24, "MONTHS", "6.5", List.of("SENIOR", "EMPLOYEE"), "COMPOUND");
        r.setCompoundingFrequency("MONTHLY");
        FdCalculationResponse res = requestCalc.calculate(r, "alice123", "t");
        assertEquals(new BigDecimal("8.50"), res.effectiveRate());
        assertEquals(new BigDecimal("59229.74"), res.maturityAmount());
    }

    @Test
    void lab_l6_payload_with_category_names_and_lowercase_unit_is_accepted() {
        FdCalculationResponse res = requestCalc.calculate(
                request("100000", 12, "months", "6.5", List.of("Senior Citizen", "Employee"), null), "alice123", "t");
        assertEquals("SIMPLE", res.interestType());
        assertEquals(new BigDecimal("108500.00"), res.maturityAmount());
    }

    @Test
    void profile_mode_uses_the_logged_in_customers_own_categories() {
        FdCalculationResponse res = profileCalc.calculate(
                request("100000", 12, "MONTHS", "6.5", List.of(), "SIMPLE"), "ravi", "t");
        assertEquals(List.of("EMPLOYEE", "PREMIUM_USER"), res.categories());
        assertEquals(new BigDecimal("9.50"), res.effectiveRate());
    }

    @Test
    void profile_mode_without_a_customer_uses_the_ticked_categories() {
        // a guest, admin or officer has no customer profile: REQUEST mode, so their ticked categories count
        assertEquals("REQUEST", profileCalc.categories(null, "", false).categorySource());
        assertEquals("PROFILE", profileCalc.categories(null, "t", true).categorySource());
        FdCalculationResponse res = profileCalc.calculate(
                request("100000", 12, "MONTHS", "6.5", List.of("SENIOR"), "SIMPLE"), null, "");
        assertEquals(List.of("SENIOR"), res.categories());
    }

    @Test
    void no_category_means_base_rate_only() {
        FdCalculationResponse res = requestCalc.calculate(
                request("100000", 12, "MONTHS", "6.5", List.of(), "SIMPLE"), "anyone", "t");
        assertEquals(new BigDecimal("0.00"), res.appliedAddOn());
        assertEquals(new BigDecimal("6.50"), res.effectiveRate());
    }

    @Test
    void amount_below_1000_is_rejected() {
        CalculationException ex = assertThrows(CalculationException.class, () -> requestCalc.calculate(
                request("500", 12, "MONTHS", "6.5", List.of(), "SIMPLE"), "bob", "t"));
        assertEquals("VALIDATION_ERROR", ex.getCode());
        assertTrue(ex.getDetails().get(0).contains("1,000"));
    }

    @Test
    void term_outside_the_allowed_range_is_rejected() {
        CalculationException ex = assertThrows(CalculationException.class, () -> requestCalc.calculate(
                request("100000", 200, "MONTHS", "6.5", List.of(), "SIMPLE"), "bob", "t"));
        assertTrue(ex.getDetails().get(0).contains("between 1 and 120"));
    }

    @Test
    void days_term_must_be_at_least_7_days() {
        assertThrows(CalculationException.class, () -> requestCalc.calculate(
                request("100000", 6, "DAYS", "6.5", List.of(), "SIMPLE"), "bob", "t"));
    }

    @Test
    void local_mode_needs_a_base_rate() {
        assertThrows(CalculationException.class, () -> requestCalc.calculate(
                request("100000", 12, "MONTHS", null, List.of(), "SIMPLE"), "bob", "t"));
    }

    @Test
    void unknown_category_is_rejected_with_code() {
        CalculationException ex = assertThrows(CalculationException.class, () -> requestCalc.calculate(
                request("100000", 12, "MONTHS", "6.5", List.of("ROYALTY"), "SIMPLE"), "bob", "t"));
        assertEquals("UNKNOWN_CATEGORY", ex.getCode());
    }

    @Test
    void categories_list_shows_each_add_on_in_local_mode() {
        var list = requestCalc.categories(null, "t", true);
        assertEquals("LOCAL", list.rateSource());
        assertEquals("REQUEST", list.categorySource());
        var premium = list.categories().stream().filter(c -> c.code().equals("PREMIUM_USER")).findFirst().orElseThrow();
        assertEquals(new BigDecimal("2.00"), premium.additionalRatePercent());
        assertEquals("General", list.categories().stream()
                .filter(c -> c.code().equals("GENERAL")).findFirst().orElseThrow().name());
    }
}

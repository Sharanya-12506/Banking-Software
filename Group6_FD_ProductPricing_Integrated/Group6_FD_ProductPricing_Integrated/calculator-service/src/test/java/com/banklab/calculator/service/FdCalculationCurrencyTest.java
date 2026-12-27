package com.banklab.calculator.service;

import com.banklab.calculator.TestSettings;
import com.banklab.calculator.auth.DevUserStore;
import com.banklab.calculator.config.CalculatorProperties;
import com.banklab.calculator.dto.FdCalculationRequest;
import com.banklab.calculator.dto.FdCalculationResponse;
import com.banklab.calculator.dto.ProductInfo;
import com.banklab.calculator.dto.Term;
import com.banklab.calculator.exception.CalculationException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rates from products (PRODUCT mode) in currencies that write money differently: INR 2 decimals, JPY 0, KWD 3.
 * The rate still comes from product-service's fd-rate (stubbed here); only rounding and amount checks follow the
 * product's currency.
 */
class FdCalculationCurrencyTest {

    /** product-service stand-in: the V13 products, each quoting its GENERAL base rate. */
    private static final class StubProducts extends ProductClient {
        private final Map<String, BigDecimal> baseRates = Map.of(
                "FD-INR", new BigDecimal("6.50"), "FD-JPY", new BigDecimal("0.40"), "FD-KWD", new BigDecimal("3.25"));

        StubProducts(CalculatorProperties props) {
            super(props);
        }

        @Override
        public List<ProductInfo> activeFdProducts(String token) {
            return List.of(
                    new ProductInfo("FD-INR", "Fixed Deposit - Indian Rupee", "INR", new BigDecimal("6.50"),
                            new BigDecimal("9.00"), new BigDecimal("1000"), new BigDecimal("10000000"), "QUARTERLY"),
                    new ProductInfo("FD-JPY", "Fixed Deposit - Japanese Yen", "JPY", new BigDecimal("0.40"),
                            new BigDecimal("1.50"), new BigDecimal("100000"), new BigDecimal("500000000"), "QUARTERLY"),
                    new ProductInfo("FD-KWD", "Fixed Deposit - Kuwaiti Dinar", "KWD", new BigDecimal("3.25"),
                            new BigDecimal("5.00"), new BigDecimal("100"), new BigDecimal("500000"), "QUARTERLY"));
        }

        @Override
        public JsonNode fdRate(String productCode, List<String> categories, BigDecimal amount, int tenureMonths,
                               LocalDate asOf, String token) {
            BigDecimal base = baseRates.get(productCode);
            ObjectNode quote = JsonNodeFactory.instance.objectNode();
            quote.put("BASE_RATE", base);
            quote.put("EFFECTIVE_RATE", base);
            quote.putObject("EXTRAS");
            quote.put("MAX_RATE_APPLIED", false);
            return quote;
        }
    }

    private FdCalculationService calc;

    @BeforeEach
    void setUp() {
        CalculatorProperties local = TestSettings.local("REQUEST");
        CalculatorProperties props = new CalculatorProperties(new CalculatorProperties.Rates("PRODUCT"), local.jwt(),
                local.categories(), local.customer(), local.devAuth(), local.product(), local.report());
        calc = new FdCalculationService(props, new StubProducts(props),
                new CustomerProfileService(props, new DevUserStore()));
    }

    private FdCalculationResponse run(String product, String principal, String interestType) {
        return calc.calculate(request(product, principal, interestType), null, "t");
    }

    private static FdCalculationRequest request(String product, String principal, String interestType) {
        FdCalculationRequest r = new FdCalculationRequest();
        r.setProductCode(product);
        r.setPrincipal(new BigDecimal(principal));
        r.setTerm(new Term(12, "MONTHS"));
        r.setCategories(List.of());
        r.setInterestType(interestType);
        r.setCompoundingFrequency("QUARTERLY");
        return r;
    }

    private CalculationException rejected(String product, String principal) {
        return assertThrows(CalculationException.class, () -> run(product, principal, "SIMPLE"));
    }

    @Test
    void yen_amounts_have_no_decimals() {
        // 100000 x (1 + 0.004 / 4)^4 = 100400.6004 -> 100401 yen
        FdCalculationResponse res = run("FD-JPY", "100000", "COMPOUND");
        assertEquals("JPY", res.currencyCode());
        assertEquals(new BigDecimal("100401"), res.maturityAmount());
        assertEquals(new BigDecimal("401"), res.interestEarned());
        assertEquals(0, res.maturityAmount().scale());
    }

    @Test
    void dinar_amounts_keep_three_decimals() {
        // 1000.125 x 3.25% for one year = 32.5040625 -> 32.504; maturity 1032.629
        FdCalculationResponse res = run("FD-KWD", "1000.125", "SIMPLE");
        assertEquals("KWD", res.currencyCode());
        assertEquals(new BigDecimal("1032.629"), res.maturityAmount());
        assertEquals(new BigDecimal("32.504"), res.interestEarned());
    }

    @Test
    void rupee_results_are_unchanged() {
        // the same case as bob_general_compound_quarterly_gives_106660_16_and_apy_6_66 in LOCAL mode
        FdCalculationResponse res = run("FD-INR", "100000", "COMPOUND");
        assertEquals("INR", res.currencyCode());
        assertEquals(new BigDecimal("106660.16"), res.maturityAmount());
        assertEquals(new BigDecimal("6660.16"), res.interestEarned());
        assertEquals(new BigDecimal("6.66"), res.apy());
    }

    @Test
    void a_principal_with_more_decimals_than_its_currency_is_rejected() {
        CalculationException yen = rejected("FD-JPY", "100000.5");
        assertEquals("VALIDATION_ERROR", yen.getCode());
        assertEquals(400, yen.getStatus().value());
        assertEquals("JPY amounts can't have decimals.", yen.getDetails().get(0));

        assertEquals("KWD amounts can have at most 3 decimal places.", rejected("FD-KWD", "1000.1255").getDetails().get(0));
        assertEquals("INR amounts can have at most 2 decimal places.", rejected("FD-INR", "1000.555").getDetails().get(0));
    }

    @Test
    void trailing_zeros_are_not_extra_decimals() {
        assertEquals(new BigDecimal("100400"), run("FD-JPY", "100000.00", "SIMPLE").maturityAmount());
    }

    @Test
    void the_request_itself_accepts_a_third_decimal_for_dinars() {
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        assertTrue(validator.validate(request("FD-KWD", "1000.125", "SIMPLE")).isEmpty());
        assertEquals("Deposit amount can have at most 3 decimal places",
                validator.validate(request("FD-KWD", "1000.1255", "SIMPLE")).iterator().next().getMessage());
    }

    @Test
    void the_products_own_limits_apply_in_its_currency() {
        assertEquals("Minimum deposit for FD-JPY is 100000 JPY.", rejected("FD-JPY", "50000").getDetails().get(0));
        assertEquals("Maximum deposit for FD-KWD is 500000.000 KWD.", rejected("FD-KWD", "500000.001").getDetails().get(0));
        // 100 KWD is the product's minimum: the calculator's own rupee minimum (1,000) does not apply to it
        assertEquals(new BigDecimal("103.250"), run("FD-KWD", "100", "SIMPLE").maturityAmount());
    }
}

package com.banklab.calculator.service;

import com.banklab.calculator.exception.CalculationException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Category codes, names and the product-service code mapping (Lab L10). */
class CategoryCatalogTest {

    @Test
    void accepts_a_code_in_any_case() {
        assertEquals("SENIOR", CategoryCatalog.requireKnown(" senior "));
    }

    @Test
    void accepts_the_display_name_used_in_the_lab_payload() {
        assertEquals("SENIOR", CategoryCatalog.requireKnown("Senior Citizen"));
        assertEquals("EMPLOYEE", CategoryCatalog.requireKnown("employee"));
    }

    @Test
    void rejects_an_unknown_category_with_a_clear_code() {
        CalculationException ex = assertThrows(CalculationException.class,
                () -> CategoryCatalog.requireKnown("ROYALTY"));
        assertEquals("UNKNOWN_CATEGORY", ex.getCode());
    }

    @Test
    void senior_is_called_senior_citizen_in_product_service() {
        assertEquals("SENIOR_CITIZEN", CategoryCatalog.toProductCode("SENIOR"));
        assertEquals("SENIOR", CategoryCatalog.toCalculatorCode("SENIOR_CITIZEN"));
        assertEquals("EMPLOYEE", CategoryCatalog.toProductCode("EMPLOYEE"));
    }

    @Test
    void customer_service_codes_are_translated_to_calculator_codes() {
        assertEquals("GENERAL", CategoryCatalog.fromCustomerCode("REGULAR"));
        assertEquals("SENIOR", CategoryCatalog.fromCustomerCode("senior_citizen"));
        assertEquals("EMPLOYEE", CategoryCatalog.fromCustomerCode("EMPLOYEE"));
        assertEquals("GENERAL", CategoryCatalog.requireKnown(CategoryCatalog.fromCustomerCode("REGULAR")));
    }

    @Test
    void builtin_add_ons_match_the_lab_rate_table() {
        assertEquals(new BigDecimal("1.00"), CategoryCatalog.findLocal("SENIOR").orElseThrow().additionalRatePercent());
        assertEquals(new BigDecimal("1.00"), CategoryCatalog.findLocal("EMPLOYEE").orElseThrow().additionalRatePercent());
        assertEquals(new BigDecimal("2.00"), CategoryCatalog.findLocal("PREMIUM_USER").orElseThrow().additionalRatePercent());
        assertEquals(new BigDecimal("0.00"), CategoryCatalog.findLocal("GENERAL").orElseThrow().additionalRatePercent());
    }
}

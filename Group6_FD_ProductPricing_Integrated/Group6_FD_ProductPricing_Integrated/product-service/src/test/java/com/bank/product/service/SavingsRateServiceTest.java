package com.bank.product.service;

import com.bank.product.model.*;
import com.bank.product.repository.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Savings rates stack by the same rule as FDs (RateStacking). */
@ExtendWith(MockitoExtension.class)
class SavingsRateServiceTest {
    @Mock ProductRepository products;
    @Mock ProductRateRepository rates;

    private void savingsProduct(boolean withSuperSenior) {
        Product p = new Product();
        p.setProductCode("SAV-INR");
        p.setProductType("SAVINGS");
        p.setStatus(ProductStatus.ACTIVE);
        p.setMaxRate(new BigDecimal("6.00"));
        when(products.findById("SAV-INR")).thenReturn(Optional.of(p));
        List<ProductRate> rows = new ArrayList<>(List.of(row("S-GEN", "GENERAL", "3.00"), row("S-WOM", "WOMEN", "0.25"),
                row("S-SEN", "SENIOR_CITIZEN", "0.50")));
        if (withSuperSenior) rows.add(row("S-SUP", "SUPER_SENIOR", "0.75"));
        when(rates.findByProduct_ProductCode("SAV-INR")).thenReturn(rows);
    }

    private static ProductRate row(String id, String category, String extraOrBase) {
        CustomerCategory c = new CustomerCategory();
        c.setCategoryCode(category);
        ProductRate r = new ProductRate();
        r.setRateId(id);
        r.setCategory(c);
        boolean general = "GENERAL".equals(category);
        r.setBaseRate(new BigDecimal(general ? extraOrBase : "3.00"));
        r.setAdditionalRatePercent(general ? BigDecimal.ZERO : new BigDecimal(extraOrBase));
        return r;
    }

    @Test
    void superSeniorReplacesSenior() {
        savingsProduct(true);
        var q = new SavingsRateService(products, rates)
                .quote("SAV-INR", List.of("WOMEN", "SENIOR_CITIZEN", "SUPER_SENIOR"), LocalDate.now());
        assertEquals(List.of("WOMEN", "SUPER_SENIOR"), List.copyOf(q.extras().keySet()));
        assertEquals(0, q.effectiveRate().compareTo(new BigDecimal("4.00")));
    }

    @Test
    void fallsBackToSeniorWithoutASuperSeniorRow() {
        savingsProduct(false);
        var q = new SavingsRateService(products, rates)
                .quote("SAV-INR", List.of("WOMEN", "SENIOR_CITIZEN", "SUPER_SENIOR"), LocalDate.now());
        assertEquals(List.of("WOMEN", "SENIOR_CITIZEN"), List.copyOf(q.extras().keySet()));
        assertEquals(0, q.effectiveRate().compareTo(new BigDecimal("3.75")));
    }
}

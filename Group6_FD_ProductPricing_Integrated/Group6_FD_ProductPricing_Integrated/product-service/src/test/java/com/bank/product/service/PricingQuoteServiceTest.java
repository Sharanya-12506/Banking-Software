package com.bank.product.service;

import com.bank.product.exception.BadRequestException;
import com.bank.product.model.*;
import com.bank.product.repository.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PricingQuoteServiceTest {
    @Mock ProductRepository products;
    @Mock ProductRateRepository rates;
    @Mock ProductFeeRepository fees;
    @Mock CustomerCategoryRepository categories;

    @Test
    void selectsCategoryRateWithinAmountTenureAndDate() {
        Product product = activeProduct();
        CustomerCategory senior = new CustomerCategory();
        senior.setCategoryCode("SENIOR_CITIZEN");
        ProductRate generic = rate("GENERAL", null, "6.50", "0.00");
        ProductRate specific = rate("SENIOR", senior, "6.50", "0.50");
        specific.setMinTenureMonths(12);
        specific.setMaxTenureMonths(24);
        specific.setMinAmount(new BigDecimal("1000"));
        specific.setMaxAmount(new BigDecimal("100000"));
        specific.setEffectiveDate(LocalDate.now().minusDays(1));
        when(products.findAggregate("FD001")).thenReturn(Optional.of(product));
        when(categories.existsById("SENIOR_CITIZEN")).thenReturn(true);
        when(rates.findByProduct_ProductCode("FD001")).thenReturn(List.of(generic, specific));

        var quote = new PricingQuoteService(products, rates, fees, categories)
                .quote("fd001", "senior_citizen", new BigDecimal("5000"), 12, LocalDate.now());

        assertEquals("SENIOR", quote.rateId());
        assertEquals(0, quote.effectiveRate().compareTo(new BigDecimal("7.00")));
    }

    @Test
    void feesForAllCustomersAreQuotedToAGeneralCustomerButOtherCategoriesFeesAreNot() {
        Product product = activeProduct();
        ProductRate generic = rate("GENERAL", null, "6.50", "0.00");
        CustomerCategory senior = new CustomerCategory();
        senior.setCategoryCode("SENIOR_CITIZEN");
        ProductFeeRate everyone = fee("FD001-PEN", null);
        ProductFeeRate seniorsOnly = fee("FD001-SNR", senior);
        when(products.findAggregate("FD001")).thenReturn(Optional.of(product));
        when(categories.existsById("GENERAL")).thenReturn(true);
        when(rates.findByProduct_ProductCode("FD001")).thenReturn(List.of(generic));
        when(fees.findByProduct_ProductCode("FD001")).thenReturn(List.of(everyone, seniorsOnly));

        var quote = new PricingQuoteService(products, rates, fees, categories)
                .quote("FD001", "GENERAL", new BigDecimal("5000"), 12, LocalDate.now());

        assertEquals(List.of("FD001-PEN"), quote.fees().stream().map(f -> f.feeRateId()).toList());
    }

    private ProductFeeRate fee(String id, CustomerCategory category) {
        ProductFeeRate f = new ProductFeeRate();
        f.setFeeRateId(id);
        f.setProduct(activeProduct());
        f.setCategory(category);
        f.setFeeType("PREMATURE_PENALTY");
        f.setFeeName("Premature withdrawal penalty");
        f.setFeePercent(new BigDecimal("1.00"));
        f.setEffectiveDate(LocalDate.of(2026, 1, 1));
        return f;
    }

    @Test
    void blocksQuoteForDraftProduct() {
        Product product = activeProduct();
        product.setStatus(ProductStatus.DRAFT);
        when(products.findAggregate("FD001")).thenReturn(Optional.of(product));

        assertThrows(BadRequestException.class, () -> new PricingQuoteService(products, rates, fees, categories)
                .quote("FD001", null, new BigDecimal("5000"), 12, LocalDate.now()));
        verifyNoInteractions(rates);
    }

    private Product activeProduct() {
        Product p = new Product();
        p.setProductCode("FD001");
        p.setStatus(ProductStatus.ACTIVE);
        p.setEffectiveDate(LocalDate.now().minusDays(10));
        p.setMinAmount(new BigDecimal("1000"));
        p.setMaxAmount(new BigDecimal("100000"));
        p.setMaxRate(new BigDecimal("7.50"));
        return p;
    }

    private ProductRate rate(String id, CustomerCategory category, String base, String extra) {
        ProductRate r = new ProductRate();
        r.setRateId(id);
        r.setCategory(category);
        r.setBaseRate(new BigDecimal(base));
        r.setAdditionalRatePercent(new BigDecimal(extra));
        r.setEffectiveRate(r.getBaseRate().add(r.getAdditionalRatePercent()));
        return r;
    }

    // ---------------------------------------------------------------- stacked FD rate (category rates spec 1.2 / 1.3)

    private CustomerCategory cat(String code) {
        CustomerCategory c = new CustomerCategory();
        c.setCategoryCode(code);
        return c;
    }

    /** FDREG-like matrix for 12 months: general 6.40; women +0.10, senior +0.50, super senior +0.60, military +0.25,
     *  employee +1.00, premium +0.25. */
    private com.bank.product.dto.FdRateResponse stacked(String maxRate, List<String> categoriesOfCustomer) {
        Product product = activeProduct();
        product.setMaxRate(new BigDecimal(maxRate));
        when(products.findAggregate("FD001")).thenReturn(Optional.of(product));
        when(rates.findByProduct_ProductCode("FD001")).thenReturn(List.of(
                rate("R-GEN", cat("GENERAL"), "6.40", "0.00"),
                rate("R-WOM", cat("WOMEN"), "6.40", "0.10"),
                rate("R-SEN", cat("SENIOR_CITIZEN"), "6.40", "0.50"),
                rate("R-SUP", cat("SUPER_SENIOR"), "6.40", "0.60"),
                rate("R-MIL", cat("MILITARY"), "6.40", "0.25"),
                rate("R-EMP", cat("EMPLOYEE"), "6.40", "1.00"),
                rate("R-PRE", cat("PREMIUM_USER"), "6.40", "0.25")));
        return new PricingQuoteService(products, rates, fees, categories)
                .stackedQuote("FD001", categoriesOfCustomer, new BigDecimal("50000"), 12, LocalDate.now());
    }

    @Test
    void womenAndSeniorExtrasStack() {
        var q = stacked("8.50", List.of("WOMEN", "SENIOR_CITIZEN"));
        assertEquals("R-GEN", q.baseRateId());
        assertEquals(List.of("WOMEN", "SENIOR_CITIZEN"), List.copyOf(q.extras().keySet()));
        assertEquals(0, q.effectiveRate().compareTo(new BigDecimal("7.00")));
        assertFalse(q.maxRateApplied());
    }

    @Test
    void superSeniorReplacesSenior() {
        var q = stacked("8.50", List.of("WOMEN", "SENIOR_CITIZEN", "SUPER_SENIOR"));
        assertEquals(List.of("WOMEN", "SUPER_SENIOR"), List.copyOf(q.extras().keySet()));
        assertEquals(0, q.effectiveRate().compareTo(new BigDecimal("7.10")));
    }

    @Test
    void totalIsCappedAtMaxRateWithNoExtraDropped() {
        var everything = stacked("8.50", List.of("WOMEN", "SUPER_SENIOR", "EMPLOYEE", "MILITARY", "PREMIUM_USER"));
        assertEquals(5, everything.extras().size());
        assertEquals(0, everything.uncappedRate().compareTo(new BigDecimal("8.60")));
        assertTrue(everything.maxRateApplied());
        assertEquals(0, everything.effectiveRate().compareTo(new BigDecimal("8.50")));

        var lowCap = stacked("6.95", List.of("WOMEN", "SENIOR_CITIZEN"));
        assertEquals(2, lowCap.extras().size());
        assertEquals(0, lowCap.effectiveRate().compareTo(new BigDecimal("6.95")));
    }

    @Test
    void generalOnlyAndUnpricedCategoriesAreSkipped() {
        var q = stacked("8.50", List.of("REGULAR", "UNKNOWN_CATEGORY"));
        assertTrue(q.extras().isEmpty());
        assertEquals(0, q.effectiveRate().compareTo(new BigDecimal("6.40")));
    }
}

package com.bank.product.service;

import com.bank.product.dto.FdRateResponse;
import com.bank.product.dto.PricingQuoteResponse;
import com.bank.product.dto.ProductFeeDtos.ProductFeeResponse;
import com.bank.product.exception.BadRequestException;
import com.bank.product.exception.NotFoundException;
import com.bank.product.model.*;
import com.bank.product.repository.*;
import com.bank.product.time.BusinessTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service @RequiredArgsConstructor
public class PricingQuoteService {
    private final ProductRepository products;
    private final ProductRateRepository rates;
    private final ProductFeeRepository fees;
    private final CustomerCategoryRepository categories;

    @Transactional(readOnly = true)
    public PricingQuoteResponse quote(String code, String customerCategory, BigDecimal amount,
                                      int tenureMonths, LocalDate requestedDate) {
        String productCode = SubmissionRules.code(code);
        String categoryCode = SubmissionRules.optionalCode(customerCategory);
        LocalDate date = requestedDate == null ? BusinessTime.today() : requestedDate;
        Product product = openProduct(code, productCode, amount, tenureMonths, date);
        if (categoryCode != null && !categories.existsById(categoryCode))
            throw new BadRequestException("Unknown CATEGORY_CODE: " + categoryCode);

        ProductRate selected = rates.findByProduct_ProductCode(productCode).stream()
                .filter(r -> matchesCategory(r.getCategory(), categoryCode))
                .filter(r -> within(tenureMonths, r.getMinTenureMonths(), r.getMaxTenureMonths()))
                .filter(r -> within(amount, r.getMinAmount(), r.getMaxAmount()))
                .filter(r -> within(date, r.getEffectiveDate(), r.getExpiryDate()))
                .sorted(Comparator.comparing((ProductRate r) -> r.getCategory() == null ? 1 : 0)
                        .thenComparing(ProductRate::getRateId))
                .findFirst().orElseThrow(() -> new NotFoundException("No applicable product rate"));
        BigDecimal additional = selected.getAdditionalRatePercent() == null ? BigDecimal.ZERO : selected.getAdditionalRatePercent();
        BigDecimal effective = selected.getEffectiveRate() == null ? selected.getBaseRate().add(additional) : selected.getEffectiveRate();
        if (product.getMaxRate() != null && effective.compareTo(product.getMaxRate()) > 0)
            throw new BadRequestException("Effective rate exceeds the product MAX_RATE");
        List<ProductFeeResponse> applicableFees = fees.findByProduct_ProductCode(productCode).stream()
                .filter(f -> matchesCategory(f.getCategory(), categoryCode))
                .filter(f -> within(date, f.getEffectiveDate(), f.getExpiryDate()))
                .sorted(Comparator.comparing(ProductFeeRate::getFeeRateId))
                .map(this::feeResponse).toList();
        return new PricingQuoteResponse(productCode, categoryCode, amount, tenureMonths, date,
                selected.getRateId(), selected.getBaseRate(), additional, effective, applicableFees);
    }

    /**
     * The FD rate for a customer: the GENERAL row that fits the tenure, amount and date, plus the stacked extras of
     * every given category the product prices for them (RateStacking), capped at MAX_RATE. The categories are the
     * ones the customer qualifies for; working that out from the profile is the caller's job.
     */
    @Transactional(readOnly = true)
    public FdRateResponse stackedQuote(String code, List<String> categoryCodes, BigDecimal amount,
                                       int tenureMonths, LocalDate requestedDate) {
        String productCode = SubmissionRules.code(code);
        LocalDate date = requestedDate == null ? BusinessTime.today() : requestedDate;
        Product product = openProduct(code, productCode, amount, tenureMonths, date);

        List<ProductRate> fitting = rates.findByProduct_ProductCode(productCode).stream()
                .filter(r -> within(tenureMonths, r.getMinTenureMonths(), r.getMaxTenureMonths()))
                .filter(r -> within(amount, r.getMinAmount(), r.getMaxAmount()))
                .filter(r -> within(date, r.getEffectiveDate(), r.getExpiryDate()))
                .sorted(Comparator.comparing(ProductRate::getRateId))
                .toList();
        // the GENERAL row (or a row for all customers) is the base
        ProductRate general = fitting.stream()
                .filter(r -> r.getCategory() == null || RateStacking.GENERAL.equals(r.getCategory().getCategoryCode()))
                .min(Comparator.comparing((ProductRate r) -> r.getCategory() == null ? 1 : 0).thenComparing(ProductRate::getRateId))
                .orElseThrow(() -> new NotFoundException("No general rate for " + productCode + " fits "
                        + tenureMonths + " months and this amount on " + date));
        Map<String, BigDecimal> priced = new LinkedHashMap<>();
        for (ProductRate r : fitting) {
            if (r.getCategory() == null || r.getAdditionalRatePercent() == null) continue;
            priced.putIfAbsent(r.getCategory().getCategoryCode(), r.getAdditionalRatePercent());
        }
        BigDecimal base = rateOf(general);
        RateStacking.Result stacked = RateStacking.stack(base, categoryCodes, priced, product.getMaxRate());
        return new FdRateResponse(productCode, amount, tenureMonths, date, general.getRateId(), base, stacked.extras(),
                stacked.uncappedRate(), product.getMaxRate(), stacked.capped(), stacked.effectiveRate());
    }

    /** An ACTIVE product, open on the date, whose amount and tenure limits allow this deposit. */
    private Product openProduct(String code, String productCode, BigDecimal amount, int tenureMonths, LocalDate date) {
        if (amount == null || amount.signum() <= 0 || tenureMonths <= 0)
            throw new BadRequestException("AMOUNT and TENURE_MONTHS must be positive");
        Product product = products.findAggregate(productCode)
                .orElseThrow(() -> new NotFoundException("Product not found: " + code));
        if (product.getStatus() != ProductStatus.ACTIVE || product.getEffectiveDate().isAfter(date)
                || (product.getExpiryDate() != null && product.getExpiryDate().isBefore(date)))
            throw new BadRequestException("Product is not active on " + date);
        if ((product.getMinAmount() != null && amount.compareTo(product.getMinAmount()) < 0)
                || (product.getMaxAmount() != null && amount.compareTo(product.getMaxAmount()) > 0))
            throw new BadRequestException("AMOUNT is outside the product limits");
        if ((product.getMinTermMonths() != null && product.getMinTermMonths() > 0 && tenureMonths < product.getMinTermMonths())
                || (product.getMaxTermMonths() != null && product.getMaxTermMonths() > 0 && tenureMonths > product.getMaxTermMonths()))
            throw new BadRequestException("TENURE_MONTHS is outside the product limits");
        return product;
    }

    /** A row's own rate: its effective rate, else base + additional. */
    private static BigDecimal rateOf(ProductRate r) {
        if (r.getEffectiveRate() != null) return r.getEffectiveRate();
        return r.getBaseRate().add(r.getAdditionalRatePercent() == null ? BigDecimal.ZERO : r.getAdditionalRatePercent());
    }

    private boolean matchesCategory(CustomerCategory category, String requested) {
        return category == null || category.getCategoryCode().equals(requested);
    }

    private static <T extends Comparable<T>> boolean within(T value, T min, T max) {
        return (min == null || value.compareTo(min) >= 0) && (max == null || value.compareTo(max) <= 0);
    }

    private ProductFeeResponse feeResponse(ProductFeeRate f) {
        return new ProductFeeResponse(f.getFeeRateId(), f.getProduct().getProductCode(),
                f.getCategory() == null ? null : f.getCategory().getCategoryCode(), f.getFeeType(), f.getFeeName(),
                f.getFeeAmount(), f.getFeePercent(), f.getTriggerEvent(), f.getEffectiveDate(), f.getExpiryDate(),
                f.getAuditEffectiveDate(), f.getAuditCrud(), f.getAuditUserId(), f.getAuditWorkstationId(),
                f.getAuditProgramId(), f.getAuditHostTimestamp(), f.getAuditLocalTimestamp(),
                f.getAuditAcceptanceTimestamp(), f.getAuditAcceptanceOffsetTimestamp(), f.getAuditUuid());
    }
}

package com.bank.product.service;

import com.bank.product.dto.SavingsRateResponse;
import com.bank.product.exception.BadRequestException;
import com.bank.product.exception.NotFoundException;
import com.bank.product.model.Product;
import com.bank.product.model.ProductRate;
import com.bank.product.model.ProductStatus;
import com.bank.product.repository.ProductRateRepository;
import com.bank.product.repository.ProductRepository;
import com.bank.product.time.BusinessTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Savings account pricing. A customer can qualify for several extras at once (e.g. a woman who is a senior
 * citizen) and they stack by the same rule as FDs (RateStacking): base (GENERAL row) + the extra of every
 * qualifying category, Super Senior replacing Senior, the total capped at MAX_RATE.
 */
@Service @RequiredArgsConstructor
public class SavingsRateService {
    static final String BASE_CATEGORY = "GENERAL";

    private final ProductRepository products;
    private final ProductRateRepository rates;

    @Transactional(readOnly = true)
    public SavingsRateResponse quote(String code, List<String> categoryCodes, LocalDate requestedDate) {
        String productCode = SubmissionRules.code(code);
        LocalDate date = requestedDate == null ? BusinessTime.today() : requestedDate;
        Product product = products.findById(productCode)
                .orElseThrow(() -> new NotFoundException("Product not found: " + code));
        if (!"SAVINGS".equalsIgnoreCase(product.getProductType()))
            throw new BadRequestException(productCode + " is not a savings product");
        if (product.getStatus() != ProductStatus.ACTIVE)
            throw new BadRequestException("Product " + productCode + " is not active");

        Map<String, ProductRate> byCategory = new LinkedHashMap<>();
        for (ProductRate r : rates.findByProduct_ProductCode(productCode)) {
            if (r.getCategory() != null && within(date, r.getEffectiveDate(), r.getExpiryDate()))
                byCategory.put(r.getCategory().getCategoryCode(), r);
        }
        ProductRate base = byCategory.get(BASE_CATEGORY);
        if (base == null) throw new NotFoundException("No GENERAL (base) rate for " + productCode);

        Map<String, BigDecimal> priced = new LinkedHashMap<>();
        byCategory.forEach((category, row) -> {
            if (!category.equals(BASE_CATEGORY) && row.getAdditionalRatePercent() != null)
                priced.put(category, row.getAdditionalRatePercent());
        });
        RateStacking.Result stacked = RateStacking.stack(base.getBaseRate(), categoryCodes, priced, product.getMaxRate());
        return new SavingsRateResponse(productCode, product.getCurrency(), date, base.getBaseRate(), stacked.extras(),
                stacked.effectiveRate());
    }

    private static boolean within(LocalDate value, LocalDate min, LocalDate max) {
        return (min == null || !value.isBefore(min)) && (max == null || !value.isAfter(max));
    }
}

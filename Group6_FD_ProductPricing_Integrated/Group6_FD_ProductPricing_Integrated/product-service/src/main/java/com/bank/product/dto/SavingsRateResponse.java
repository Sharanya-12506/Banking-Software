package com.bank.product.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

/** Savings rate for one customer: the base rate plus every category extra they qualify for, added up. */
public record SavingsRateResponse(
        @JsonProperty("PRODUCT_CODE") String productCode,
        @JsonProperty("CURRENCY") String currency,
        @JsonProperty("AS_OF") LocalDate asOf,
        @JsonProperty("BASE_RATE") BigDecimal baseRate,
        @JsonProperty("EXTRAS") Map<String, BigDecimal> extras,
        @JsonProperty("EFFECTIVE_RATE") BigDecimal effectiveRate) {}

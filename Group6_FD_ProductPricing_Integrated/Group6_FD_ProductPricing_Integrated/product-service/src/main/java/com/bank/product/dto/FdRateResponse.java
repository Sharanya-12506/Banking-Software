package com.bank.product.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

/**
 * GET /products/{code}/fd-rate: the FD rate for a customer's categories. BASE_RATE_ID / BASE_RATE are the GENERAL row;
 * EXTRAS are the extras applied (stacked); EFFECTIVE_RATE is UNCAPPED_RATE limited to MAX_RATE.
 */
public record FdRateResponse(
        @JsonProperty("PRODUCT_CODE") String productCode,
        @JsonProperty("AMOUNT") BigDecimal amount,
        @JsonProperty("TENURE_MONTHS") int tenureMonths,
        @JsonProperty("AS_OF") LocalDate asOf,
        @JsonProperty("BASE_RATE_ID") String baseRateId,
        @JsonProperty("BASE_RATE") BigDecimal baseRate,
        @JsonProperty("EXTRAS") Map<String, BigDecimal> extras,
        @JsonProperty("UNCAPPED_RATE") BigDecimal uncappedRate,
        @JsonProperty("MAX_RATE") BigDecimal maxRate,
        @JsonProperty("MAX_RATE_APPLIED") boolean maxRateApplied,
        @JsonProperty("EFFECTIVE_RATE") BigDecimal effectiveRate) {}

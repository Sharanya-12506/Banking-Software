package com.banklab.fdservice.client;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.function.Function;

import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.banklab.fdservice.client.UpstreamServiceException.Reason;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * REST client for Group 2's Product & Pricing service (port 8083,
 * fd.clients.product-pricing.base-url). That service names its JSON fields
 * in UPPER_SNAKE case, so responses are read into the wire records below and mapped
 * onto our own projections. Every call carries the FD service's own token
 * ({@link ServiceTokenProvider}) because the service rejects anonymous requests.
 */
@Component
public class ProductPricingClientImpl implements ProductPricingClient {

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ProductWire(
            @JsonProperty("PRODUCT_CODE") String productCode,
            @JsonProperty("PRODUCT_NAME") String productName,
            @JsonProperty("CURRENCY") String currency,
            @JsonProperty("DEFAULT_COMPOUNDING_FREQUENCY") String defaultCompoundingFrequency,
            @JsonProperty("DEFAULT_PAYOUT_FREQUENCY") String defaultPayoutFrequency,
            @JsonProperty("DEFAULT_MATURITY_INSTRUCTION") String defaultMaturityInstruction,
            @JsonProperty("STATUS") String status,
            @JsonProperty("MIN_AMOUNT") BigDecimal minAmount,
            @JsonProperty("MAX_AMOUNT") BigDecimal maxAmount) {

        ProductDetails toDetails() {
            // G2's PRODUCTS has no default interest type yet (ERD §14), so booking uses ours.
            return new ProductDetails(productCode, productName, currency, defaultCompoundingFrequency,
                    defaultPayoutFrequency, defaultMaturityInstruction, null, status, minAmount, maxAmount);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RateWire(
            @JsonProperty("RATE_ID") String rateId,
            @JsonProperty("PRODUCT_CODE") String productCode,
            @JsonProperty("CATEGORY_CODE") String categoryCode,
            @JsonProperty("MIN_TENURE_MONTHS") Integer minTenureMonths,
            @JsonProperty("MAX_TENURE_MONTHS") Integer maxTenureMonths,
            @JsonProperty("MIN_AMOUNT") BigDecimal minAmount,
            @JsonProperty("MAX_AMOUNT") BigDecimal maxAmount,
            @JsonProperty("EFFECTIVE_RATE") BigDecimal effectiveRate,
            @JsonProperty("EFFECTIVE_DATE") LocalDate effectiveDate,
            @JsonProperty("EXPIRY_DATE") LocalDate expiryDate) {

        RateDetails toDetails() {
            return new RateDetails(rateId, productCode, minTenureMonths, effectiveRate, effectiveDate, expiryDate,
                    categoryCode, maxTenureMonths, minAmount, maxAmount);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record CategoryWire(
            @JsonProperty("CATEGORY_CODE") String categoryCode,
            @JsonProperty("CATEGORY_NAME") String categoryName) {

        CategoryDetails toDetails() {
            return new CategoryDetails(categoryCode, categoryName);
        }
    }

    private final RestClient restClient;
    private final ServiceTokenProvider tokens;

    public ProductPricingClientImpl(RestClient productPricingRestClient, ServiceTokenProvider tokens) {
        this.restClient = productPricingRestClient;
        this.tokens = tokens;
    }

    @Override
    public ProductDetails getProduct(String productCode) {
        try {
            ProductWire product = get("/products/{productCode}", productCode, ProductWire.class);
            if (product == null) {
                throw new ProductPricingClientException(
                        "Product not found for productCode=" + productCode, Reason.NOT_FOUND);
            }
            return product.toDetails();
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 404) {
                throw new ProductPricingClientException(
                        "Product not found for productCode=" + productCode, Reason.NOT_FOUND, e);
            }
            throw new ProductPricingClientException(
                    "Product & Pricing service error resolving productCode=" + productCode
                            + " (HTTP " + e.getStatusCode().value() + ")",
                    Reason.UPSTREAM_ERROR, e);
        } catch (RestClientException e) {
            throw new ProductPricingClientException(
                    "Product & Pricing service unreachable resolving productCode=" + productCode,
                    Reason.UPSTREAM_ERROR, e);
        }
    }

    @Override
    public Optional<RateDetails> getRate(String rateId) {
        return fetchOptional(rateId, "/api/product-rate/{id}", RateWire.class, RateWire::toDetails, "rateId");
    }

    @Override
    public Optional<CategoryDetails> getCategory(String categoryCode) {
        return fetchOptional(categoryCode, "/api/customer-category/{id}", CategoryWire.class, CategoryWire::toDetails,
                "categoryCode");
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record StackedRateWire(
            @JsonProperty("BASE_RATE_ID") String baseRateId,
            @JsonProperty("BASE_RATE") BigDecimal baseRate,
            @JsonProperty("EXTRAS") java.util.Map<String, BigDecimal> extras,
            @JsonProperty("UNCAPPED_RATE") BigDecimal uncappedRate,
            @JsonProperty("MAX_RATE") BigDecimal maxRate,
            @JsonProperty("MAX_RATE_APPLIED") boolean maxRateApplied,
            @JsonProperty("EFFECTIVE_RATE") BigDecimal effectiveRate) {
        StackedRate toRate() {
            return new StackedRate(baseRateId, baseRate, extras == null ? java.util.Map.of() : extras, uncappedRate,
                    maxRate, maxRateApplied, effectiveRate);
        }
    }

    @Override
    public StackedRate getStackedRate(String productCode, java.util.List<String> categoryCodes, BigDecimal amount,
            int tenureMonths, LocalDate asOf) {
        String what = "an FD rate for " + productCode + " (" + amount.toPlainString() + ", " + tenureMonths + " months)";
        try {
            RestClient.RequestHeadersSpec<?> request = restClient.get().uri(u -> u.path("/products/{code}/fd-rate")
                    .queryParam("CATEGORY_CODES", String.join(",", categoryCodes))
                    .queryParam("AMOUNT", amount.toPlainString())
                    .queryParam("TENURE_MONTHS", tenureMonths)
                    .queryParam("AS_OF", asOf)
                    .build(productCode));
            String token = tokens.token();
            if (token != null) {
                request = request.header("Authorization", "Bearer " + token);
            }
            StackedRateWire body = request.retrieve().body(StackedRateWire.class);
            if (body == null || body.effectiveRate() == null) {
                throw new ProductPricingClientException("No rate returned for " + what, Reason.NOT_FOUND);
            }
            return body.toRate();
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            if (status == 400 || status == 404) {
                throw new ProductPricingClientException("No rate available for " + what, Reason.NOT_FOUND, e);
            }
            throw new ProductPricingClientException("Product & Pricing service error resolving " + what
                    + " (HTTP " + status + ")", Reason.UPSTREAM_ERROR, e);
        } catch (RestClientException e) {
            throw new ProductPricingClientException("Product & Pricing service unreachable resolving " + what,
                    Reason.UPSTREAM_ERROR, e);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record FeeWire(
            @JsonProperty("FEE_RATE_ID") String feeRateId,
            @JsonProperty("PRODUCT_CODE") String productCode,
            @JsonProperty("CATEGORY_CODE") String categoryCode,
            @JsonProperty("FEE_TYPE") String feeType,
            @JsonProperty("FEE_AMOUNT") BigDecimal feeAmount,
            @JsonProperty("FEE_PERCENT") BigDecimal feePercent,
            @JsonProperty("TRIGGER_EVENT") String triggerEvent) {
        ProductFee toFee() {
            return new ProductFee(feeRateId, categoryCode, feeType, feeAmount, feePercent, triggerEvent);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record FeePageWire(@JsonProperty("items") java.util.List<FeeWire> items) {
    }

    @Override
    public java.util.List<ProductFee> getFees(String productCode, LocalDate asOf) {
        String what = "the fees of " + productCode + " on " + asOf;
        try {
            RestClient.RequestHeadersSpec<?> request = restClient.get().uri(u -> u.path("/api/product-fee")
                    .queryParam("PRODUCT_CODE", productCode)
                    .queryParam("AS_OF", asOf)
                    .queryParam("limit", 500)
                    .build());
            String token = tokens.token();
            if (token != null) {
                request = request.header("Authorization", "Bearer " + token);
            }
            FeePageWire body = request.retrieve().body(FeePageWire.class);
            // a product-service without the PRODUCT_CODE filter answers with every product's fees: keep this one's
            return body == null || body.items() == null ? java.util.List.of()
                    : body.items().stream().filter(f -> productCode.equalsIgnoreCase(f.productCode()))
                            .map(FeeWire::toFee).toList();
        } catch (RestClientResponseException e) {
            throw new ProductPricingClientException("Product & Pricing service error reading " + what
                    + " (HTTP " + e.getStatusCode().value() + ")", Reason.UPSTREAM_ERROR, e);
        } catch (RestClientException e) {
            throw new ProductPricingClientException("Product & Pricing service unreachable reading " + what,
                    Reason.UPSTREAM_ERROR, e);
        }
    }

    private <W> W get(String uriTemplate, String id, Class<W> wireType) {
        RestClient.RequestHeadersSpec<?> request = restClient.get().uri(uriTemplate, id);
        String token = tokens.token();
        if (token != null) {
            request = request.header("Authorization", "Bearer " + token);
        }
        return request.retrieve().body(wireType);
    }

    /**
     * Shared by getRate/getCategory, which both treat "absent" and "not found" the
     * same way (empty) and differ only in URI template and the field name used in
     * error messages. getProduct doesn't use this — it must throw NOT_FOUND rather
     * than return empty, since a product is required, not optional.
     */
    private <W, T> Optional<T> fetchOptional(String id, String uriTemplate, Class<W> wireType, Function<W, T> mapper,
            String fieldName) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(get(uriTemplate, id, wireType)).map(mapper);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 404) {
                return Optional.empty();
            }
            throw new ProductPricingClientException(
                    "Product & Pricing service error resolving " + fieldName + "=" + id
                            + " (HTTP " + e.getStatusCode().value() + ")", Reason.UPSTREAM_ERROR, e);
        } catch (RestClientException e) {
            throw new ProductPricingClientException(
                    "Product & Pricing service unreachable resolving " + fieldName + "=" + id, Reason.UPSTREAM_ERROR, e);
        }
    }
}

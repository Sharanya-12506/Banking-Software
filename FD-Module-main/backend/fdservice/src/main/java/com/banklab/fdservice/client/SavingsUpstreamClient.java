package com.banklab.fdservice.client;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.banklab.fdservice.client.UpstreamServiceException.Reason;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * REST calls the savings accounts need: who the customer is (customer service) and what rate they
 * get (Product &amp; Pricing). Every call forwards the caller's own login token, so each service
 * applies its own access rules (a customer only ever sees their own profile).
 */
@Component
public class SavingsUpstreamClient {

    public record CurrentUser(String username, String role, String custId) {
    }

    public record CustomerProfile(String custId, String fullName, String gender, LocalDate dateOfBirth,
            String status, String custCategoryCode, String countryOfOrigin, String currencyCode) {
    }

    public record SavingsRate(
            @JsonProperty("PRODUCT_CODE") String productCode,
            @JsonProperty("CURRENCY") String currency,
            @JsonProperty("BASE_RATE") BigDecimal baseRate,
            @JsonProperty("EXTRAS") Map<String, BigDecimal> extras,
            @JsonProperty("EFFECTIVE_RATE") BigDecimal effectiveRate) {
    }

    private final RestClient customer;
    private final RestClient product;
    private final String internalKey;

    public SavingsUpstreamClient(@Value("${fd.clients.customer.base-url}") String customerUrl,
            @Value("${fd.clients.product-service.base-url}") String productUrl,
            @Value("${fd.clients.savings.internal-key:}") String internalKey) {
        this.internalKey = internalKey;
        // URLConnection factory: see ProductPricingClientConfig (JDK HttpClient fails on some Windows setups).
        this.customer = RestClient.builder().baseUrl(customerUrl).requestFactory(new SimpleClientHttpRequestFactory()).build();
        this.product = RestClient.builder().baseUrl(productUrl).requestFactory(new SimpleClientHttpRequestFactory()).build();
    }

    public CurrentUser currentUser(String token) {
        return call("customer service", "current user", () -> customer.get().uri("/api/auth/me")
                .header("Authorization", "Bearer " + token).retrieve().body(CurrentUser.class));
    }

    /** The signed-in customer's own profile. */
    public CustomerProfile ownProfile(String token) {
        return call("customer service", "customer profile", () -> customer.get().uri("/api/customer/profile")
                .header("Authorization", "Bearer " + token).retrieve().body(CustomerProfile.class));
    }

    /** Any customer's profile with no user behind the call (the maturity batch), by X-Internal-Key. */
    public CustomerProfile customerInternal(String custId) {
        return call("customer service", "customer " + custId, () -> customer.get().uri("/api/internal/customers/{id}", custId)
                .header("X-Internal-Key", internalKey).retrieve().body(CustomerProfile.class));
    }

    /** Any customer's profile (bank officer / admin token). */
    public CustomerProfile customer(String custId, String token) {
        return call("customer service", "customer " + custId, () -> customer.get().uri("/api/customer/{id}", custId)
                .header("Authorization", "Bearer " + token).retrieve().body(CustomerProfile.class));
    }

    public SavingsRate savingsRate(String productCode, List<String> categories, String token) {
        return call("Product & Pricing", "savings product " + productCode, () -> product.get()
                .uri(u -> u.path("/api/product/{code}/savings-rate")
                        .queryParam("CATEGORY_CODES", String.join(",", categories)).build(productCode))
                .header("Authorization", "Bearer " + token).retrieve().body(SavingsRate.class));
    }

    private static <T> T call(String service, String what, java.util.function.Supplier<T> request) {
        try {
            return request.get();
        } catch (RestClientResponseException e) {
            Reason reason = e.getStatusCode().value() == 404 ? Reason.NOT_FOUND : Reason.UPSTREAM_ERROR;
            throw new SavingsClientException(service + " could not return " + what + " (HTTP "
                    + e.getStatusCode().value() + ")", reason, e);
        } catch (RestClientException e) {
            throw new SavingsClientException(service + " is unreachable while resolving " + what,
                    Reason.UPSTREAM_ERROR, e);
        }
    }

    public static class SavingsClientException extends UpstreamServiceException {
        SavingsClientException(String message, Reason reason, Throwable cause) {
            super(message, reason, cause);
        }
    }
}

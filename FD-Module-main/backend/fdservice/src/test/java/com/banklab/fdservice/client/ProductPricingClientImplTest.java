package com.banklab.fdservice.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.banklab.fdservice.client.UpstreamServiceException.Reason;

import io.jsonwebtoken.Jwts;

/**
 * The real client against a mocked Product &amp; Pricing service: UPPER_SNAKE JSON
 * is mapped onto our projections, every call carries the FD service's own token,
 * and 404s / outages map the same way the stub-era contract promised.
 */
class ProductPricingClientImplTest {

    private static final String SECRET = "a-plain-text-test-secret-that-is-long-enough!";
    private static final String BASE = "http://product.test";

    private MockRestServiceServer server;
    private ProductPricingClientImpl client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE);
        server = MockRestServiceServer.bindTo(builder).build();
        client = new ProductPricingClientImpl(builder.build(), new ServiceTokenProvider(SECRET));
    }

    @Test
    void feesAreReadForOneProductAndDateAndOtherProductsRowsAreDropped() {
        server.expect(requestTo(BASE + "/api/product-fee?PRODUCT_CODE=FDLAB1&AS_OF=2026-07-16&limit=500"))
                .andExpect(header("Authorization", org.hamcrest.Matchers.startsWith("Bearer ")))
                .andRespond(withSuccess("""
                        {"items":[
                         {"FEE_RATE_ID":"FDLAB1-WDC","PRODUCT_CODE":"FDLAB1","CATEGORY_CODE":null,
                          "FEE_TYPE":"WITHDRAWAL_CHARGE","FEE_AMOUNT":200.00,"FEE_PERCENT":null,
                          "TRIGGER_EVENT":"PREMATURE_WITHDRAWAL","AUD_UUID":"x"},
                         {"FEE_RATE_ID":"LON001-PRC","PRODUCT_CODE":"LON001","CATEGORY_CODE":null,
                          "FEE_TYPE":"PROCESSING","FEE_AMOUNT":null,"FEE_PERCENT":1.5}],
                         "limit":500,"offset":0,"total":2}
                        """, MediaType.APPLICATION_JSON));

        var fees = client.getFees("FDLAB1", LocalDate.parse("2026-07-16"));

        assertThat(fees).containsExactly(new ProductFee("FDLAB1-WDC", null, "WITHDRAWAL_CHARGE",
                new java.math.BigDecimal("200.00"), null, "PREMATURE_WITHDRAWAL"));
        server.verify();
    }

    @Test
    void feesUnreachableIsAnUpstreamError() {
        server.expect(requestTo(BASE + "/api/product-fee?PRODUCT_CODE=FDLAB1&AS_OF=2026-07-16&limit=500"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThatThrownBy(() -> client.getFees("FDLAB1", LocalDate.parse("2026-07-16")))
                .isInstanceOf(ProductPricingClientException.class)
                .extracting("reason").isEqualTo(Reason.UPSTREAM_ERROR);
    }

    @Test
    void productIsReadFromUpperSnakeJsonWithTheServiceToken() {
        server.expect(requestTo(BASE + "/products/FDLAB1"))
                .andExpect(request -> {
                    String auth = request.getHeaders().getFirst("Authorization");
                    assertThat(auth).startsWith("Bearer ");
                    var claims = Jwts.parser()
                            .verifyWith(com.banklab.fdservice.config.JwtAuthenticationFilter.buildSigningKey(SECRET))
                            .build().parseSignedClaims(auth.substring(7)).getPayload();
                    assertThat(claims.getSubject()).isEqualTo("fd-service");
                    assertThat(claims.get("role")).isEqualTo("SERVICE");
                })
                .andRespond(withSuccess("""
                        {"PRODUCT_CODE":"FDLAB1","PRODUCT_NAME":"Fixed Deposit - Lab Test","CURRENCY":"INR",
                         "DEFAULT_COMPOUNDING_FREQUENCY":"MONTHLY","DEFAULT_PAYOUT_FREQUENCY":"MATURITY",
                         "DEFAULT_MATURITY_INSTRUCTION":"RENEW_PRINCIPAL","STATUS":"ACTIVE",
                         "MIN_AMOUNT":1000.00,"MAX_AMOUNT":10000000.00,"TDS_RATE":10.0,"AUD_UUID":"x"}
                        """, MediaType.APPLICATION_JSON));

        ProductDetails product = client.getProduct("FDLAB1");

        assertThat(product.productCode()).isEqualTo("FDLAB1");
        assertThat(product.currency()).isEqualTo("INR");
        assertThat(product.defaultPayoutFrequency()).isEqualTo("MATURITY");
        assertThat(product.defaultMaturityInstruction()).isEqualTo("RENEW_PRINCIPAL");
        assertThat(product.defaultInterestType()).isNull();
        assertThat(product.status()).isEqualTo("ACTIVE");
        assertThat(product.minAmount()).isEqualByComparingTo("1000");
        assertThat(product.maxAmount()).isEqualByComparingTo("10000000");
        server.verify();
    }

    @Test
    void rateRowIsReadFromTheRateMatrixEndpoint() {
        server.expect(requestTo(BASE + "/api/product-rate/LAB1-SENIOR"))
                .andExpect(header("Authorization", org.hamcrest.Matchers.startsWith("Bearer ")))
                .andRespond(withSuccess("""
                        {"RATE_ID":"LAB1-SENIOR","PRODUCT_CODE":"FDLAB1","CATEGORY_CODE":"SENIOR_CITIZEN",
                         "MIN_TENURE_MONTHS":0,"MAX_TENURE_MONTHS":120,"MIN_AMOUNT":null,"MAX_AMOUNT":null,
                         "BASE_RATE":6.5,"ADDITIONAL_RATE_PERCENT":1.0,"EFFECTIVE_RATE":7.5,
                         "EFFECTIVE_DATE":"2026-01-01","EXPIRY_DATE":null}
                        """, MediaType.APPLICATION_JSON));

        RateDetails rate = client.getRate("LAB1-SENIOR").orElseThrow();

        assertThat(rate.productCode()).isEqualTo("FDLAB1");
        assertThat(rate.categoryCode()).isEqualTo("SENIOR_CITIZEN");
        assertThat(rate.minTenureMonths()).isZero();
        assertThat(rate.maxTenureMonths()).isEqualTo(120);
        assertThat(rate.effectiveRate()).isEqualByComparingTo("7.5");
        assertThat(rate.effectiveDate()).isEqualTo(LocalDate.parse("2026-01-01"));
        assertThat(rate.expiryDate()).isNull();
        assertThat(rate.minAmount()).isNull();
    }

    @Test
    void categoryIsReadFromTheCustomerCategoryEndpoint() {
        server.expect(requestTo(BASE + "/api/customer-category/GENERAL"))
                .andRespond(withSuccess("{\"CATEGORY_CODE\":\"GENERAL\",\"CATEGORY_NAME\":\"General\"}",
                        MediaType.APPLICATION_JSON));

        assertThat(client.getCategory("GENERAL")).contains(new CategoryDetails("GENERAL", "General"));
    }

    @Test
    void missingProductIsNotFoundAndMissingRateIsEmpty() {
        server.expect(requestTo(BASE + "/products/NOPE")).andRespond(withStatus(HttpStatus.NOT_FOUND));
        server.expect(requestTo(BASE + "/api/product-rate/NOPE")).andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThatThrownBy(() -> client.getProduct("NOPE"))
                .isInstanceOf(ProductPricingClientException.class)
                .extracting(e -> ((ProductPricingClientException) e).getReason()).isEqualTo(Reason.NOT_FOUND);
        assertThat(client.getRate("NOPE")).isEmpty();
    }

    @Test
    void rejectedTokenIsAnUpstreamError() {
        server.expect(requestTo(BASE + "/products/FDLAB1")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> client.getProduct("FDLAB1"))
                .isInstanceOf(ProductPricingClientException.class)
                .hasMessageContaining("HTTP 401")
                .extracting(e -> ((ProductPricingClientException) e).getReason()).isEqualTo(Reason.UPSTREAM_ERROR);
    }
}

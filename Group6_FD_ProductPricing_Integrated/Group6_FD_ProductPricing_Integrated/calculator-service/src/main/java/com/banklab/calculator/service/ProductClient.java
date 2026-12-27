package com.banklab.calculator.service;

import com.banklab.calculator.config.CalculatorProperties;
import com.banklab.calculator.dto.ProductInfo;
import com.banklab.calculator.exception.CalculationException;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Talks to the teammates' product-service (port 8083) - Lab L6 "integrate with Product and Pricing".
 * Every call forwards the logged-in user's own token, because product-service checks it. A guest has no
 * token: then no Authorization header is sent and product-service answers from its public (ACTIVE-only) catalogue.
 */
@Component
public class ProductClient {

    private final RestClient rest;
    private final CalculatorProperties.Product config;

    public ProductClient(CalculatorProperties properties) {
        this.config = properties.product();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(config.timeoutMs()));
        factory.setReadTimeout(Duration.ofMillis(config.timeoutMs()));
        this.rest = RestClient.builder().baseUrl(config.baseUrl()).requestFactory(factory).build();
    }

    /** ACTIVE fixed-deposit products (the dropdown shows only these). */
    public List<ProductInfo> activeFdProducts(String token) {
        JsonNode body = get(config.productsPath() + "?limit=500", token);
        List<ProductInfo> result = new ArrayList<>();
        for (JsonNode p : body.path("items")) {
            if ("FD".equalsIgnoreCase(p.path("PRODUCT_TYPE").asText())
                    && "ACTIVE".equalsIgnoreCase(p.path("STATUS").asText())) {
                result.add(toProductInfo(p));
            }
        }
        return result;
    }

    /** The rate matrix rows of one product (base rate and add-on per category and tenure band). */
    public List<JsonNode> rateRows(String productCode, String token) {
        JsonNode body = get(config.ratesPath() + "/product/" + productCode, token);
        List<JsonNode> rows = new ArrayList<>();
        body.forEach(rows::add);
        return rows;
    }

    /**
     * product-service's GET /products/{code}/fd-rate: the GENERAL rate plus every given category's extra, stacked
     * and capped at MAX_RATE. Null when no rate fits the term and amount (HTTP 400/404).
     */
    public JsonNode fdRate(String productCode, List<String> categories, java.math.BigDecimal amount, int tenureMonths,
                           java.time.LocalDate asOf, String token) {
        String path = config.productsPath() + "/" + productCode + "/fd-rate?CATEGORY_CODES=" + String.join(",", categories)
                + "&AMOUNT=" + amount.toPlainString() + "&TENURE_MONTHS=" + tenureMonths + "&AS_OF=" + asOf;
        try {
            return get(path, token);
        } catch (CalculationException ex) {
            if ("PRODUCT_SERVICE_ERROR".equals(ex.getCode()) && ex.getMessage() != null
                    && (ex.getMessage().contains("HTTP 400") || ex.getMessage().contains("HTTP 404"))) {
                return null;
            }
            throw ex;
        }
    }

    /** Category code -> display name, from product-service. */
    public Map<String, String> categoryNames(String token) {
        JsonNode body = get(config.categoriesPath(), token);
        Map<String, String> names = new HashMap<>();
        for (JsonNode c : body.path("items")) {
            names.put(c.path("CATEGORY_CODE").asText(), c.path("CATEGORY_NAME").asText());
        }
        return names;
    }

    public String baseUrl() {
        return config.baseUrl();
    }

    private JsonNode get(String path, String token) {
        try {
            JsonNode body = rest.get()
                    .uri(path)
                    .headers(h -> {
                        if (token != null && !token.isBlank()) {
                            h.set("Authorization", "Bearer " + token);
                        }
                    })
                    .retrieve()
                    .body(JsonNode.class);
            return body == null ? com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.arrayNode() : body;
        } catch (ResourceAccessException ex) {
            throw CalculationException.unavailable("PRODUCT_SERVICE_UNREACHABLE",
                    "Product service is not reachable at " + config.baseUrl()
                            + ". Start product-service first (port 8083).");
        } catch (HttpClientErrorException.Unauthorized | HttpClientErrorException.Forbidden ex) {
            throw CalculationException.badGateway("PRODUCT_SERVICE_AUTH",
                    "Product service answered HTTP " + ex.getStatusCode().value()
                            + ". The JWT secret of calculator-service and product-service must be the same"
                            + " (local-config/dev-secrets.properties).");
        } catch (HttpStatusCodeException ex) {
            throw CalculationException.badGateway("PRODUCT_SERVICE_ERROR",
                    "Product service answered HTTP " + ex.getStatusCode().value() + ".");
        }
    }

    private static ProductInfo toProductInfo(JsonNode p) {
        return new ProductInfo(
                p.path("PRODUCT_CODE").asText(),
                p.path("PRODUCT_NAME").asText(),
                p.path("CURRENCY").isTextual() ? p.path("CURRENCY").asText() : "INR",
                decimal(p, "MIN_RATE"),
                decimal(p, "MAX_RATE"),
                decimal(p, "MIN_AMOUNT"),
                decimal(p, "MAX_AMOUNT"),
                p.path("DEFAULT_COMPOUNDING_FREQUENCY").isNull() ? null
                        : p.path("DEFAULT_COMPOUNDING_FREQUENCY").asText());
    }

    private static BigDecimal decimal(JsonNode node, String field) {
        JsonNode v = node.path(field);
        return v.isNumber() ? v.decimalValue() : null;
    }
}

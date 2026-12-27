package com.banklab.calculator.service;

import com.banklab.calculator.auth.DevUserStore;
import com.banklab.calculator.config.CalculatorProperties;
import com.banklab.calculator.exception.CalculationException;
import com.banklab.calculator.time.BusinessTime;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.List;

/**
 * Finds the customer categories of the logged-in user (Lab L10: "calculator fetches the
 * logged-in user's category").
 *   calculator.customer.source=DEV    -> built-in demo users (DevUserStore)
 *   calculator.customer.source=REMOTE -> Group 10's GET /api/customer/profile
 */
@Service
public class CustomerProfileService {

    /** Field names Group 10 may use for the category (see README section 18). */
    private static final List<String> CATEGORY_FIELDS =
            List.of("custCategoryCode", "categoryCode", "classification", "customerClassification");

    /** Decided by facts on the profile (gender, date of birth), never by a staff-set category. */
    private static final java.util.Set<String> FACT_BASED = java.util.Set.of("WOMEN", "SENIOR", "SUPER_SENIOR");

    private final CalculatorProperties.Customer config;
    private final DevUserStore users;
    private final RestClient remote;

    public CustomerProfileService(CalculatorProperties properties, DevUserStore users) {
        this.config = properties.customer();
        this.users = users;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(config.timeoutMs()));
        factory.setReadTimeout(Duration.ofMillis(config.timeoutMs()));
        this.remote = RestClient.builder().baseUrl(config.baseUrl()).requestFactory(factory).build();
    }

    public List<String> categoriesOf(String username, String token) {
        if ("REMOTE".equalsIgnoreCase(config.source())) {
            return remoteCategories(token);
        }
        return users.categoriesOf(username);
    }

    private List<String> remoteCategories(String token) {
        JsonNode profile;
        try {
            profile = remote.get()
                    .uri(config.profilePath())
                    .header("Authorization", "Bearer " + token)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (ResourceAccessException ex) {
            throw CalculationException.unavailable("CUSTOMER_SERVICE_UNREACHABLE",
                    "Customer service is not reachable at " + config.baseUrl() + ".");
        } catch (HttpStatusCodeException ex) {
            throw CalculationException.badGateway("CUSTOMER_SERVICE_ERROR",
                    "Customer service answered HTTP " + ex.getStatusCode().value() + ".");
        }
        return categoriesFromProfile(profile, BusinessTime.today());
    }

    /**
     * Category rules (same as the FD service): WOMEN when the gender is FEMALE; SENIOR from {@code seniorAge} and
     * SUPER_SENIOR from {@code superSeniorAge}, by date of birth only; any other category (EMPLOYEE, MILITARY,
     * PREMIUM_USER) when staff set it as the profile's category. A staff tag never grants WOMEN / SENIOR /
     * SUPER_SENIOR. Codes are the calculator's (SENIOR = product-service SENIOR_CITIZEN).
     */
    List<String> categoriesFromProfile(JsonNode profile, LocalDate today) {
        List<String> codes = new ArrayList<>();
        if (profile == null) {
            return codes;
        }
        if ("FEMALE".equalsIgnoreCase(profile.path("gender").asText(""))) {
            codes.add("WOMEN");
        }
        String dob = profile.path("dateOfBirth").asText("");
        if (!dob.isBlank()) {
            int age = Period.between(LocalDate.parse(dob.substring(0, 10)), today).getYears();
            if (age >= config.seniorAge()) {
                codes.add("SENIOR");
            }
            if (age >= config.superSeniorAge()) {
                codes.add("SUPER_SENIOR");
            }
        }
        for (String field : CATEGORY_FIELDS) {
            JsonNode value = profile.path(field);
            List<String> tagged = new ArrayList<>();
            if (value.isTextual() && !value.asText().isBlank()) {
                tagged.add(value.asText());
            } else if (value.isArray()) {
                value.forEach(v -> tagged.add(v.asText()));
            }
            for (String t : tagged) {
                String code = CategoryCatalog.fromCustomerCode(t);
                boolean factBased = FACT_BASED.contains(code);
                if (!factBased && !"GENERAL".equals(code) && CategoryCatalog.findLocal(code).isPresent()
                        && !codes.contains(code)) {
                    codes.add(code);
                }
            }
            if (!tagged.isEmpty()) {
                break;
            }
        }
        return codes;
    }
}

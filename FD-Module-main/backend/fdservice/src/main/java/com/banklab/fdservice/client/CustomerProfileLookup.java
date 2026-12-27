package com.banklab.fdservice.client;

import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Finds the customer ID linked to the caller's login by asking the customer service
 * for the caller's own profile, forwarding the caller's token. The customer service
 * owns that login-to-customer link, so FD keeps no copy of it.
 */
@Component
public class CustomerProfileLookup {

    private final RestClient restClient;

    public CustomerProfileLookup(@Value("${fd.clients.customer.base-url:http://localhost:8080}") String baseUrl) {
        // Same synchronous client setup as ProductPricingClientConfig (see the note there).
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(new SimpleClientHttpRequestFactory())
                .build();
    }

    /** The caller's custId, or empty when the login has no customer profile yet. */
    public Optional<String> custIdFor(String bearerToken) {
        try {
            ProfileBody body = restClient.get()
                    .uri("/api/customer/profile")
                    .header("Authorization", "Bearer " + bearerToken)
                    .retrieve()
                    .body(ProfileBody.class);
            return Optional.ofNullable(body)
                    .map(ProfileBody::custId)
                    .filter(id -> id != null && !id.isBlank());
        } catch (HttpClientErrorException.NotFound ex) {
            return Optional.empty();
        } catch (RestClientException ex) {
            throw new CustomerServiceClientException(
                    "The customer service could not confirm your profile.",
                    UpstreamServiceException.Reason.UPSTREAM_ERROR, ex);
        }
    }

    /** Only the field this service needs; the rest of the profile is ignored. */
    public record ProfileBody(String custId) {
    }
}

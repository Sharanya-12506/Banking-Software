package com.banklab.fdservice.security;

import java.util.Optional;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** The caller's login token for the current request, so this service can pass it on to other services. */
public final class CallerToken {

    private CallerToken() {
    }

    /** The raw bearer token the JWT filter stored as the credentials; empty outside a logged-in request. */
    public static Optional<String> current() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getCredentials() instanceof String token && !token.isBlank()) {
            return Optional.of(token);
        }
        return Optional.empty();
    }
}

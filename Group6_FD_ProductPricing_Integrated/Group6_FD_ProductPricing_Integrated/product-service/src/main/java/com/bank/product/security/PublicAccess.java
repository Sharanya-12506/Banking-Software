package com.bank.product.security;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;

/**
 * The public catalogue reads (product list, rate rows of a product) are open to callers without a token,
 * such as the FD calculator used by a guest. Those callers only ever see ACTIVE products.
 */
public final class PublicAccess {
    private PublicAccess() {}

    public static boolean isAnonymous(Authentication authentication) {
        return authentication == null || authentication instanceof AnonymousAuthenticationToken || !authentication.isAuthenticated();
    }
}

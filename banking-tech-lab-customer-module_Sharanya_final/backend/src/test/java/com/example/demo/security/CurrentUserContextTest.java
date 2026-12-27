package com.example.demo.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers CurrentUserContext (B4.3 — service-layer role filtering) with all
 * 3 roles explicitly, per the WBS note on B4.2 ("Test with all 3 roles
 * explicitly"). Populates the SecurityContext directly with the same shape
 * JwtAuthenticationFilter produces (username as principal name, a single
 * ROLE_&lt;role&gt; authority) rather than going through a real JWT, so this
 * stays a fast, dependency-free unit test.
 */
class CurrentUserContextTest {

    private final CurrentUserContext currentUserContext = new CurrentUserContext();

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void noAuthentication_returnsEmptyUsernameAndRole() {
        assertTrue(currentUserContext.getCurrentUsername().isEmpty());
        assertTrue(currentUserContext.getCurrentRole().isEmpty());
        assertFalse(currentUserContext.hasRole(Role.ADMIN));
    }

    @Test
    void customerAuthentication_resolvesUsernameAndCustomerRole() {
        authenticateAs("jane_customer", "CUSTOMER");

        assertEquals("jane_customer", currentUserContext.getCurrentUsername().orElseThrow());
        assertEquals(Role.CUSTOMER, currentUserContext.getCurrentRole().orElseThrow());
        assertTrue(currentUserContext.hasRole(Role.CUSTOMER));
        assertFalse(currentUserContext.hasRole(Role.ADMIN));
    }

    @Test
    void bankOfficerAuthentication_resolvesBankOfficerRole() {
        authenticateAs("officer01", "BANK_OFFICER");

        assertEquals(Role.BANK_OFFICER, currentUserContext.getCurrentRole().orElseThrow());
        assertTrue(currentUserContext.hasRole(Role.BANK_OFFICER));
    }

    @Test
    void adminAuthentication_resolvesAdminRole() {
        authenticateAs("admin", "ADMIN");

        assertEquals(Role.ADMIN, currentUserContext.getCurrentRole().orElseThrow());
        assertTrue(currentUserContext.hasRole(Role.ADMIN));
    }

    @Test
    void requireOwnerOrElevated_ownerCustomerIsAllowed() {
        authenticateAs("jane_customer", "CUSTOMER");

        currentUserContext.requireOwnerOrElevated("jane_customer", Role.BANK_OFFICER, Role.ADMIN);
        // No exception -> access granted.
    }

    @Test
    void requireOwnerOrElevated_nonOwnerCustomerIsDenied() {
        authenticateAs("jane_customer", "CUSTOMER");

        assertThrows(AccessDeniedException.class, () ->
                currentUserContext.requireOwnerOrElevated("someone_else", Role.BANK_OFFICER, Role.ADMIN));
    }

    @Test
    void requireOwnerOrElevated_bankOfficerBypassesOwnershipCheck() {
        authenticateAs("officer01", "BANK_OFFICER");

        currentUserContext.requireOwnerOrElevated("jane_customer", Role.BANK_OFFICER, Role.ADMIN);
        // No exception -> BANK_OFFICER may act on any customer's resource.
    }

    @Test
    void requireOwnerOrElevated_adminBypassesOwnershipCheck() {
        authenticateAs("admin", "ADMIN");

        currentUserContext.requireOwnerOrElevated("jane_customer", Role.BANK_OFFICER, Role.ADMIN);
        // No exception -> ADMIN may act on any customer's resource.
    }

    private void authenticateAs(String username, String role) {
        List<GrantedAuthority> authorities = List.of(new SimpleGrantedAuthority("ROLE_" + role));
        Authentication authentication =
                new UsernamePasswordAuthenticationToken(username, null, authorities);
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }
}

package com.banklab.fdservice.security;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import com.banklab.fdservice.client.CustomerProfileLookup;
import com.banklab.fdservice.entity.FdAccount;
import com.banklab.fdservice.repository.FdAccountRepository;

class FdAccountAccessTest {

    private final FdAccountRepository accounts = mock(FdAccountRepository.class);
    private final CustomerProfileLookup profiles = mock(CustomerProfileLookup.class);
    private final FdAccountAccess access = new FdAccountAccess(accounts, profiles);
    private final UUID accountId = UUID.randomUUID();

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private void login(String role, String token) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "someone", token, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    private void accountOwnedBy(String custId) {
        FdAccount account = mock(FdAccount.class);
        when(account.getCustId()).thenReturn(custId);
        when(accounts.findById(accountId)).thenReturn(Optional.of(account));
    }

    @Test
    void officers_and_admins_act_on_any_account_without_a_profile_lookup() {
        login("BANK_OFFICER", null);
        assertDoesNotThrow(() -> access.requireAccountAccess(accountId));
        verifyNoInteractions(profiles);
    }

    @Test
    void a_customer_can_open_an_account_that_belongs_to_them() {
        login("CUSTOMER", "customer-token");
        accountOwnedBy("CUST00000001");
        when(profiles.custIdFor("customer-token")).thenReturn(Optional.of("CUST00000001"));
        assertDoesNotThrow(() -> access.requireAccountAccess(accountId));
    }

    @Test
    void a_customer_is_refused_another_customers_account() {
        login("CUSTOMER", "customer-token");
        accountOwnedBy("CUST00000002");
        when(profiles.custIdFor("customer-token")).thenReturn(Optional.of("CUST00000001"));
        FdAccessDeniedException ex = assertThrows(FdAccessDeniedException.class,
                () -> access.requireAccountAccess(accountId));
        assertEquals("This account belongs to another customer.", ex.getMessage());
    }

    @Test
    void a_customer_without_a_linked_profile_is_refused() {
        login("CUSTOMER", "customer-token");
        when(profiles.custIdFor("customer-token")).thenReturn(Optional.empty());
        assertThrows(FdAccessDeniedException.class, () -> access.scopeSearch(null));
    }

    @Test
    void a_customer_search_is_forced_to_their_own_customer_id() {
        login("CUSTOMER", "customer-token");
        when(profiles.custIdFor("customer-token")).thenReturn(Optional.of("CUST00000001"));
        assertEquals("CUST00000001", access.scopeSearch(null));
        assertThrows(FdAccessDeniedException.class, () -> access.scopeSearch("CUST00000002"));
    }

    @Test
    void staff_search_keeps_the_customer_filter_they_asked_for() {
        login("ADMIN", null);
        assertEquals("CUST00000002", access.scopeSearch("CUST00000002"));
        assertNull(access.scopeSearch(null));
    }
}

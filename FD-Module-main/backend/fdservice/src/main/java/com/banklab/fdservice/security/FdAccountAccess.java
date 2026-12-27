package com.banklab.fdservice.security;

import java.util.Set;
import java.util.UUID;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import com.banklab.fdservice.client.CustomerProfileLookup;
import com.banklab.fdservice.repository.FdAccountRepository;
import com.banklab.fdservice.service.FdAccountNotFoundException;

/**
 * "Own account only" rule for customers. Bank officers and admins may act on any
 * account; a customer may only reach accounts whose CUST_ID matches the customer
 * profile linked to their login.
 */
@Component
public class FdAccountAccess {

    private static final Set<String> STAFF_ROLES = Set.of("ROLE_BANK_OFFICER", "ROLE_ADMIN");

    private final FdAccountRepository accountRepository;
    private final CustomerProfileLookup profiles;

    public FdAccountAccess(FdAccountRepository accountRepository, CustomerProfileLookup profiles) {
        this.accountRepository = accountRepository;
        this.profiles = profiles;
    }

    /** Throws 403 unless the caller is staff or owns the account. */
    public void requireAccountAccess(UUID accountId) {
        if (isStaff()) {
            return;
        }
        String ownerCustId = accountRepository.findById(accountId)
                .map(account -> account.getCustId())
                .orElseThrow(() -> new FdAccountNotFoundException(accountId));
        if (!ownerCustId.equals(callerCustId())) {
            throw forbidden("This account belongs to another customer.");
        }
    }

    /**
     * For account searches: staff keep the customer filter they asked for; a customer
     * is always limited to their own CUST_ID and may not ask for anyone else's.
     */
    public String scopeSearch(String requestedCustId) {
        if (isStaff()) {
            return requestedCustId;
        }
        String own = callerCustId();
        if (requestedCustId != null && !requestedCustId.isBlank() && !requestedCustId.trim().equals(own)) {
            throw forbidden("You can only view your own accounts.");
        }
        return own;
    }

    private boolean isStaff() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return false;
        }
        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(STAFF_ROLES::contains);
    }

    private String callerCustId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getCredentials() instanceof String token) || token.isBlank()) {
            throw forbidden("Please log in again.");
        }
        return profiles.custIdFor(token)
                .orElseThrow(() -> forbidden("No customer profile is linked to this login yet."));
    }

    private static FdAccessDeniedException forbidden(String message) {
        return new FdAccessDeniedException(message);
    }
}

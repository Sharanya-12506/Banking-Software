package com.example.demo.service;

import com.example.demo.entity.AuthUser;
import com.example.demo.entity.CustomerDetails;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.repository.AuthUserRepository;
import com.example.demo.repository.CustomerDetailsRepository;
import com.example.demo.security.CurrentUserContext;
import com.example.demo.security.Role;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Row-level authorisation + PII policy for the customer module.
 *
 * <p>URL rules and {@code @PreAuthorize} decide whether a role may call an endpoint at all; this class
 * decides whether the caller may touch THIS customer: a CUSTOMER only ever reaches the record linked to
 * their own login, BANK_OFFICER and ADMIN may reach any.
 *
 * <p>PII policy: ID numbers (proof of ID, identification) are always masked unless a BANK_OFFICER or
 * ADMIN explicitly asks to unmask (logged). Contact values are masked for staff by default but shown
 * unmasked to the customer who owns them.
 */
@Component
public class CustomerAccessService {

    private static final Logger log = LoggerFactory.getLogger(CustomerAccessService.class);

    private final CustomerDetailsRepository detailsRepository;
    private final AuthUserRepository authUserRepository;
    private final CurrentUserContext currentUserContext;

    public CustomerAccessService(CustomerDetailsRepository detailsRepository,
                                 AuthUserRepository authUserRepository,
                                 CurrentUserContext currentUserContext) {
        this.detailsRepository = detailsRepository;
        this.authUserRepository = authUserRepository;
        this.currentUserContext = currentUserContext;
    }

    public String actor() {
        return currentUserContext.getCurrentUsername().orElse("SYSTEM");
    }

    public boolean isStaff() {
        return currentUserContext.hasRole(Role.BANK_OFFICER) || currentUserContext.hasRole(Role.ADMIN);
    }

    public Optional<CustomerDetails> findCurrent(String custId) {
        return detailsRepository.findById(custId).filter(c -> !"D".equals(c.getCustCrudVal()));
    }

    /**
     * Returns the customer's current row if the caller may access it.
     * A CUSTOMER probing someone else's id (or an id that does not exist) always gets 403, so ids cannot be enumerated.
     */
    public CustomerDetails requireAccess(String custId) {
        Optional<CustomerDetails> found = findCurrent(custId);
        if (found.isEmpty()) {
            if (isStaff()) {
                throw new ResourceNotFoundException("Customer not found: " + custId, "CUSTOMER_NOT_FOUND");
            }
            throw new AccessDeniedException("Caller may only access their own customer record");
        }
        CustomerDetails customer = found.get();
        String ownerUsername = customer.getUsrId() == null ? null
                : authUserRepository.findById(customer.getUsrId()).map(AuthUser::getUsrUsername).orElse(null);
        currentUserContext.requireOwnerOrElevated(ownerUsername, Role.BANK_OFFICER, Role.ADMIN);
        return customer;
    }

    public boolean canUnmask(boolean requested) {
        return requested && isStaff();
    }

    public boolean maskIds(boolean unmaskRequested) {
        return !canUnmask(unmaskRequested);
    }

    public boolean maskContacts(boolean unmaskRequested) {
        return !(currentUserContext.hasRole(Role.CUSTOMER) || canUnmask(unmaskRequested));
    }

    public void auditUnmask(String custId, boolean unmaskRequested) {
        if (canUnmask(unmaskRequested)) {
            log.info("PII UNMASKED by {} ({}) for customer {}", actor(),
                    currentUserContext.getCurrentRole().map(Enum::name).orElse("?"), custId);
        }
    }
}

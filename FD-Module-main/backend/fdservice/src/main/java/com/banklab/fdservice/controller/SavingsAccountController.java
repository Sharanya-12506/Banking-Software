package com.banklab.fdservice.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.banklab.fdservice.dto.SavingsDtos.ClosureApproval;
import com.banklab.fdservice.dto.SavingsDtos.ClosureRequest;
import com.banklab.fdservice.dto.SavingsDtos.DepositRequest;
import com.banklab.fdservice.dto.SavingsDtos.RejectRequest;
import com.banklab.fdservice.dto.SavingsDtos.SavingsAccountView;
import com.banklab.fdservice.dto.SavingsDtos.SavingsSummary;
import com.banklab.fdservice.dto.SavingsDtos.SavingsTransactionView;
import com.banklab.fdservice.service.SavingsAccountService;
import com.banklab.fdservice.service.SavingsAccountService.Caller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * Savings accounts. Every call needs the customer service's login token: a customer sees and opens
 * their own accounts; a bank officer or admin can look up any customer's, approve or reject new
 * accounts, take cash deposits, and close accounts whose holders asked to close them.
 */
@RestController
@RequestMapping("/savings-accounts")
@RequiredArgsConstructor
public class SavingsAccountController {

    private final SavingsAccountService service;

    @GetMapping
    public SavingsSummary list(@RequestParam(required = false) String custId, Authentication auth) {
        return service.list(caller(auth), custId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SavingsAccountView open(Authentication auth) {
        return service.open(caller(auth));
    }

    /** Accounts waiting for a bank officer or admin to approve them. */
    @GetMapping("/pending")
    public List<SavingsAccountView> pending(Authentication auth) {
        return service.pendingApproval(caller(auth));
    }

    @PostMapping("/{acctNum}/approve")
    public SavingsAccountView approve(@PathVariable String acctNum, Authentication auth) {
        return service.approve(caller(auth), acctNum);
    }

    @PostMapping("/{acctNum}/reject")
    public SavingsAccountView reject(@PathVariable String acctNum, @Valid @RequestBody RejectRequest request,
            Authentication auth) {
        return service.reject(caller(auth), acctNum, request.reason());
    }

    @GetMapping("/{acctNum}")
    public SavingsAccountView get(@PathVariable String acctNum, Authentication auth) {
        return service.get(caller(auth), acctNum);
    }

    @GetMapping("/{acctNum}/transactions")
    public List<SavingsTransactionView> transactions(@PathVariable String acctNum, Authentication auth) {
        return service.transactions(caller(auth), acctNum);
    }

    @PostMapping("/{acctNum}/deposits")
    public SavingsAccountView deposit(@PathVariable String acctNum, @Valid @RequestBody DepositRequest request,
            Authentication auth) {
        return service.deposit(caller(auth), acctNum, request.amount(), request.remarks());
    }

    /** The holder asks to close the account (a pending one is cancelled straight away). */
    @PostMapping("/{acctNum}/closure")
    public SavingsAccountView requestClosure(@PathVariable String acctNum,
            @Valid @RequestBody(required = false) ClosureRequest request, Authentication auth) {
        return service.requestClosure(caller(auth), acctNum, request == null ? null : request.reason());
    }

    /** Accounts whose holders asked to close them (bank officer / admin). */
    @GetMapping("/closure-requests")
    public List<SavingsAccountView> closureRequests(Authentication auth) {
        return service.closureRequests(caller(auth));
    }

    @PostMapping("/{acctNum}/closure/approve")
    public SavingsAccountView close(@PathVariable String acctNum, @Valid @RequestBody ClosureApproval request,
            Authentication auth) {
        return service.close(caller(auth), acctNum, request.payout(), request.transferTo());
    }

    @PostMapping("/{acctNum}/closure/decline")
    public SavingsAccountView declineClosure(@PathVariable String acctNum, @Valid @RequestBody RejectRequest request,
            Authentication auth) {
        return service.declineClosure(caller(auth), acctNum, request.reason());
    }

    /** The caller from the token JwtAuthenticationFilter validated (the raw token is the credentials). */
    static Caller caller(Authentication auth) {
        if (auth == null || auth instanceof AnonymousAuthenticationToken
                || !(auth.getCredentials() instanceof String token) || token.isBlank()) {
            return null;
        }
        String role = auth.getAuthorities().stream().map(a -> a.getAuthority().replaceFirst("^ROLE_", ""))
                .findFirst().orElse("");
        return new Caller(auth.getName(), role, token);
    }
}

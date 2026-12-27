package com.banklab.fdservice.controller;

import com.banklab.fdservice.security.FdAccountAccess;

import java.math.BigDecimal;
import java.util.List;
import com.banklab.fdservice.service.MaturityClosureService;
import com.banklab.fdservice.service.StatementService;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.banklab.fdservice.dto.AccountStatus;
import com.banklab.fdservice.dto.CreateFdAccountRequest;
import com.banklab.fdservice.dto.FdAccountSummary;
import com.banklab.fdservice.dto.FdTxnType;
import com.banklab.fdservice.dto.InterestPreviewRequest;
import com.banklab.fdservice.dto.InterestPreviewResponse;
import com.banklab.fdservice.dto.PageResponse;
import com.banklab.fdservice.dto.PrematureWithdrawalRequest;
import com.banklab.fdservice.dto.PrematureWithdrawalResponse;
import com.banklab.fdservice.dto.RenewFdAccountRequest;
import com.banklab.fdservice.dto.WithdrawalQuoteResponse;
import com.banklab.fdservice.service.FdAccountQueryService;
import com.banklab.fdservice.service.FdAccountService;
import com.banklab.fdservice.service.MaturityRenewalService;
import com.banklab.fdservice.service.PrematureWithdrawalService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/fd-accounts")
@RequiredArgsConstructor
public class FdAccountController {

    private final MaturityClosureService closure;
    private final StatementService statements;

    private final FdAccountService fdAccountService;
    private final FdAccountQueryService queryService;
    private final PrematureWithdrawalService withdrawalService;
    private final MaturityRenewalService maturityRenewalService;
    private final FdAccountAccess access;

    @PostMapping
    public ResponseEntity<com.banklab.fdservice.dto.FdAccount> createAccount(
            @Valid @RequestBody CreateFdAccountRequest request, Authentication auth) {
        com.banklab.fdservice.dto.FdAccount created = fdAccountService.createAccount(request,
                SavingsAccountController.caller(auth));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping
    public PageResponse<FdAccountSummary> searchAccounts(
            @RequestParam(required = false) String custId,
            @RequestParam(required = false) String acctNum,
            @RequestParam(required = false) AccountStatus status,
            @RequestParam(required = false) String productCode,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return queryService.search(access.scopeSearch(custId), acctNum, status, productCode, page, size);
    }

    @GetMapping("/{accountId}")
    public com.banklab.fdservice.dto.FdAccount getAccount(@PathVariable UUID accountId) {
        access.requireAccountAccess(accountId);
        return queryService.getAccount(accountId);
    }

    @GetMapping("/{accountId}/transactions")
    public PageResponse<com.banklab.fdservice.dto.FdTransaction> listTransactions(
            @PathVariable UUID accountId,
            @RequestParam(required = false) FdTxnType txnType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        access.requireAccountAccess(accountId);
        return queryService.listTransactions(accountId, txnType, fromDate, toDate, page, size);
    }

    @PostMapping("/{accountId}/interest-calculations")
    public InterestPreviewResponse calculateInterestPreview(@PathVariable UUID accountId,
            @Valid @RequestBody InterestPreviewRequest request) {
        return queryService.previewInterest(accountId, request);
    }

    @PostMapping("/{accountId}/withdrawal-quote")
    public WithdrawalQuoteResponse quoteEarlyWithdrawal(@PathVariable UUID accountId) {
        access.requireAccountAccess(accountId);
        return withdrawalService.quote(accountId);
    }

    @PostMapping("/{accountId}/withdraw")
    public PrematureWithdrawalResponse processEarlyWithdrawal(@PathVariable UUID accountId,
            @Valid @RequestBody(required = false) PrematureWithdrawalRequest request) {
        access.requireAccountAccess(accountId);
        return withdrawalService.withdraw(accountId, request);
    }

    /** Officer-triggered closure of a matured account (manual L19); the nightly batch does the same. */
    @PostMapping("/{accountId}/close-matured")
    public com.banklab.fdservice.dto.FdAccount closeMatured(@PathVariable UUID accountId) {
        access.requireAccountAccess(accountId);
        return closure.close(accountId);
    }

    /** Statement snapshots for one account, newest first (manual L17). */
    @GetMapping("/{accountId}/statements")
    public List<StatementView> listStatements(@PathVariable UUID accountId) {
        access.requireAccountAccess(accountId);
        return statements.listFor(accountId).stream()
                .map(s -> new StatementView(s.getStmtDate(), s.getPrincipalBal(), s.getAccruedInt(), s.getSts()))
                .toList();
    }

    public record StatementView(java.time.LocalDate statementDate, BigDecimal principalBalance,
            BigDecimal accruedInterest, String status) {
    }

    @PostMapping("/{accountId}/renew")
    public ResponseEntity<com.banklab.fdservice.dto.FdAccount> renewAtMaturity(@PathVariable UUID accountId,
            @Valid @RequestBody(required = false) RenewFdAccountRequest request, Authentication auth) {
        access.requireAccountAccess(accountId);
        return ResponseEntity.status(HttpStatus.CREATED).body(maturityRenewalService.renew(accountId, request,
                SavingsAccountController.caller(auth)));
    }

    /**
     * The rate the customer would get: the product's GENERAL rate plus every category extra their profile qualifies
     * for, capped at the max rate. A customer always gets their own (custId ignored); staff pass custId.
     */
    @GetMapping("/rate-quote")
    public FdAccountService.RateQuote rateQuote(@RequestParam String productCode, @RequestParam BigDecimal principal,
            @RequestParam int tenureMonths, @RequestParam(required = false) String custId, Authentication auth) {
        return fdAccountService.quoteRate(SavingsAccountController.caller(auth), custId, productCode, principal, tenureMonths);
    }
}

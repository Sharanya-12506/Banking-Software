package com.banklab.fdservice.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** Request/response shapes for /savings-accounts. Amounts are already scaled to the currency's ISO 4217 decimals. */
public final class SavingsDtos {

    private SavingsDtos() {
    }

    public record SavingsAccountView(
            String acctNum,
            String custId,
            String custName,
            String productCode,
            String currencyCode,
            int currencyDecimals,
            BigDecimal balance,
            BigDecimal accruedInterest,
            BigDecimal baseRate,
            BigDecimal interestRate,
            String rateExtras,
            String status,
            LocalDate openDate,
            LocalDate lastInterestCreditDate,
            String decidedBy,
            LocalDate decidedDate,
            String rejectReason,
            LocalDate closeRequestedDate,
            String closeRequestReason,
            String closeDeclineReason,
            String closedBy,
            LocalDate closedDate) {
    }

    public record SavingsTransactionView(
            Long id,
            String type,
            String drCr,
            BigDecimal amount,
            BigDecimal balanceBefore,
            BigDecimal balanceAfter,
            String currencyCode,
            LocalDate txnDate,
            LocalDateTime txnTs,
            String ref,
            String remarks) {
    }

    /** Cash paid in at the branch (bank officer / admin). */
    public record DepositRequest(@NotNull @Positive BigDecimal amount, @Size(max = 200) String remarks) {
    }

    /** Why a bank officer / admin turned down a new account; shown to the customer. */
    public record RejectRequest(@NotBlank @Size(max = 200) String reason) {
    }

    /** A customer asks to close their account; the reason is optional. */
    public record ClosureRequest(@Size(max = 200) String reason) {
    }

    /** How a bank officer / admin pays out what's left when closing: CASH at the branch, or TRANSFER to transferTo. */
    public record ClosureApproval(@Pattern(regexp = "CASH|TRANSFER", message = "must be CASH or TRANSFER") String payout,
            @Size(max = 20) String transferTo) {
    }

    /** What a customer can still do, so the screen can disable "Open account" with a reason. */
    public record SavingsSummary(int maxAccounts, long openAccounts, java.util.List<SavingsAccountView> accounts) {
    }
}

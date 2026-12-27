package com.banklab.fdservice.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.banklab.fdservice.client.ProductDetails;
import com.banklab.fdservice.client.ProductPricingClient;
import com.banklab.fdservice.client.StackedRate;
import com.banklab.fdservice.dto.AccountStatus;
import com.banklab.fdservice.dto.RenewFdAccountRequest;
import com.banklab.fdservice.entity.FdAccount;
import com.banklab.fdservice.entity.FdAccountRole;
import com.banklab.fdservice.repository.FdAccountRepository;
import com.banklab.fdservice.repository.FdAccountRoleRepository;

import lombok.RequiredArgsConstructor;

/**
 * Renewal at maturity: customer- or staff-initiated (Renew), or automatic by the MATURITY batch for an FD whose
 * maturity instruction is RENEW. The old account is retained as an immutable historical contract and the renewed
 * funds form a newly numbered FD.
 */
@Service
@RequiredArgsConstructor
public class MaturityRenewalService {

    private final FdAccountRepository accountRepository;
    private final FdAccountRoleRepository roleRepository;
    private final AccountNumberGenerator accountNumberGenerator;
    private final BusinessClockService businessClock;
    private final InterestPostingService interestPosting;
    private final InterestCalculator interestCalculator;
    private final FdLedgerService ledger;
    private final ProductPricingClient products;
    private final FdAccountService fdAccounts;
    private final SavingsAccountService savingsAccounts;

    @Value("${fd.account-number.default-branch-cd}")
    private String defaultBranchCd;

    @Value("${fd.interest.default-interest-type}")
    private com.banklab.fdservice.dto.InterestType defaultInterestType;

    public com.banklab.fdservice.dto.FdAccount renew(UUID fdaId, RenewFdAccountRequest request) {
        return renew(fdaId, request, null);
    }

    /**
     * Renews at maturity. The product must still be ACTIVE (checked before anything is settled or saved). The new
     * FD is priced at today's rates for the categories the customer has today, e.g. an employee who has left loses
     * only the Employee extra. caller decides whose profile is read (the customer's own, or staff's view).
     */
    @Transactional
    public com.banklab.fdservice.dto.FdAccount renew(UUID fdaId, RenewFdAccountRequest request,
            SavingsAccountService.Caller caller) {
        Integer tenureOverride = request != null ? request.tenureMonths() : null;
        return renew(fdaId, tenureOverride, businessClock.currentBusinessDate(), FdLedgerService.API_USER,
                (old, amount, tenureMonths, date) -> fdAccounts.stackedRate(caller, old.getCustId(), old.getPrdCode(),
                        amount, tenureMonths, date));
    }

    /**
     * Automatic renewal by the MATURITY batch for an FD whose maturity instruction is RENEW: same tenure, priced at
     * {@code businessDate}'s rates for the categories the customer has that day (profile read with the internal key).
     * Own transaction, so a renewal that can't go ahead rolls back cleanly and the batch pays the FD out instead.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public com.banklab.fdservice.dto.FdAccount renewAtMaturity(UUID fdaId, LocalDate businessDate) {
        return renew(fdaId, null, businessDate, FdLedgerService.BATCH_USER,
                (old, amount, tenureMonths, date) -> fdAccounts.price(old.getPrdCode(),
                        savingsAccounts.eligibleCategoriesForBatch(old.getCustId(), date), amount, tenureMonths, date));
    }

    /** How the renewed FD is priced: the caller's view of the customer (button) or the batch's. */
    private interface RenewalPricing {
        StackedRate price(FdAccount oldAccount, BigDecimal amount, int tenureMonths, LocalDate renewalDate);
    }

    private com.banklab.fdservice.dto.FdAccount renew(UUID fdaId, Integer tenureOverride, LocalDate renewalDate,
            String userId, RenewalPricing pricing) {
        FdAccount oldAccount = accountRepository.lockById(fdaId)
                .orElseThrow(() -> new FdAccountNotFoundException(fdaId));
        requireEligible(oldAccount, renewalDate);
        ProductDetails product = products.getProduct(oldAccount.getPrdCode());
        if (product.status() != null && !"ACTIVE".equalsIgnoreCase(product.status())) {
            throw new SavingsAccountException(HttpStatus.CONFLICT, "PRODUCT_NOT_ACTIVE", "Product "
                    + oldAccount.getPrdCode() + " is " + product.status().toUpperCase(java.util.Locale.ROOT)
                    + ", so this FD can't be renewed; close it to have the maturity amount paid out");
        }

        UUID transactionGroup = UUID.randomUUID();
        if (interestPosting.hasContractedRate(oldAccount)) {
            interestPosting.bringAccrualTo(oldAccount, oldAccount.getMatDt(), renewalDate, userId);
            interestPosting.settleAccruedInterest(oldAccount, oldAccount.getMatDt(), renewalDate, transactionGroup,
                    userId);
        }

        BigDecimal renewalAmount = oldAccount.getPrincipalBal();
        if (renewalAmount.signum() <= 0) {
            throw new IllegalStateException("Matured account has no positive balance to renew");
        }

        int tenureMonths = tenureOverride != null ? tenureOverride : oldAccount.getTenureMonths();
        StackedRate rate = pricing.price(oldAccount, renewalAmount, tenureMonths, renewalDate);
        FdAccount renewedAccount = renewedCopy(oldAccount, renewalAmount, tenureMonths, renewalDate, rate, userId);
        FdAccount savedRenewed = accountRepository.saveAndFlush(renewedAccount);
        roleRepository.saveAll(copyRoles(oldAccount.getFdaId(), savedRenewed.getFdaId(), renewalDate));

        ledger.postRenewalTransferOut(oldAccount, renewalAmount, renewalDate, transactionGroup, userId);
        ledger.postRenewalTransferIn(savedRenewed, renewalAmount, renewalDate, transactionGroup, userId);

        oldAccount.setSts(AccountStatus.MATURED_RENEWED.name());
        oldAccount.setClosureDt(renewalDate);
        oldAccount.stampAudit(userId, "U");
        return FdAccountMapper.toResponse(savedRenewed);
    }

    private void requireEligible(FdAccount account, LocalDate renewalDate) {
        if (!AccountStatus.ACTIVE.name().equals(account.getSts())) {
            throw new AccountNotRenewableException(AccountNotRenewableException.ACCOUNT_NOT_ACTIVE,
                    "Only an ACTIVE FD account can be renewed");
        }
        if (renewalDate.isBefore(account.getMatDt())) {
            throw new AccountNotRenewableException(AccountNotRenewableException.ACCOUNT_NOT_MATURED,
                    "FD account cannot be renewed before maturity date " + account.getMatDt());
        }
    }

    private FdAccount renewedCopy(FdAccount oldAccount, BigDecimal amount, int tenureMonths, LocalDate renewalDate,
            StackedRate rate, String userId) {
        FdAccount renewed = FdAccount.builder()
                .fdaId(UUID.randomUUID())
                .acctNum(accountNumberGenerator.generate(defaultBranchCd))
                .custId(oldAccount.getCustId())
                .prdCode(oldAccount.getPrdCode())
                .rateId(rate.baseRateId())
                .categoryCd(rate.categoryCodes())
                .ccyCd(oldAccount.getCcyCd())
                .ccyDecimals(oldAccount.getCcyDecimals())
                .principalAmt(amount)
                .principalBal(BigDecimal.ZERO.setScale(amount.scale()))
                .accruedIntAmt(BigDecimal.ZERO)
                .intRt(rate.effectiveRate())
                .intTyp(oldAccount.getIntTyp())
                .compoundFreq(oldAccount.getCompoundFreq())
                .payoutFreq(oldAccount.getPayoutFreq())
                .dayCountConv(oldAccount.getDayCountConv())
                .tdsRt(oldAccount.getTdsRt())
                .tenureMonths(tenureMonths)
                .openDt(renewalDate)
                .valueDt(renewalDate)
                .matDt(renewalDate.plusMonths(tenureMonths))
                .matInstruction(oldAccount.getMatInstruction())
                .sts(AccountStatus.ACTIVE.name())
                .renewedFromId(oldAccount.getFdaId())
                .custNameSnap(oldAccount.getCustNameSnap())
                .prdNameSnap(oldAccount.getPrdNameSnap())
                .efctvDt(renewalDate)
                // funded by the matured FD itself; payouts keep going to the same savings account
                .payoutSavingsAcct(oldAccount.getPayoutSavingsAcct())
                .build();
        renewed.setMatAmt(interestCalculator.calculate(amount,
                InterestTerms.fromAccount(renewed, defaultInterestType), renewed.getValueDt(), renewed.getMatDt())
                .maturityValue());
        renewed.stampAudit(userId, "C");
        return renewed;
    }

    private List<FdAccountRole> copyRoles(UUID oldAccountId, UUID newAccountId, LocalDate renewalDate) {
        return roleRepository.findByFdaId(oldAccountId).stream()
                .map(role -> FdAccountRole.builder()
                        .fdaId(newAccountId)
                        .custId(role.getCustId())
                        .prdRoleId(role.getPrdRoleId())
                        .roleTyp(role.getRoleTyp())
                        .isPrimary(role.getIsPrimary())
                        .efctvDt(renewalDate)
                        .build())
                .collect(Collectors.toList());
    }
}

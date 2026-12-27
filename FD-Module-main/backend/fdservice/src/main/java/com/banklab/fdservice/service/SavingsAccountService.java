package com.banklab.fdservice.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Period;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.banklab.fdservice.client.SavingsUpstreamClient;
import com.banklab.fdservice.client.SavingsUpstreamClient.CustomerProfile;
import com.banklab.fdservice.client.SavingsUpstreamClient.SavingsRate;
import com.banklab.fdservice.client.UpstreamServiceException;
import com.banklab.fdservice.dto.AccountStatus;
import com.banklab.fdservice.dto.SavingsDtos.SavingsAccountView;
import com.banklab.fdservice.dto.SavingsDtos.SavingsSummary;
import com.banklab.fdservice.dto.SavingsDtos.SavingsTransactionView;
import com.banklab.fdservice.entity.FdAccount;
import com.banklab.fdservice.entity.SavingsAccount;
import com.banklab.fdservice.entity.SavingsTransaction;
import com.banklab.fdservice.repository.FdAccountRepository;
import com.banklab.fdservice.repository.SavingsAccountRepository;
import com.banklab.fdservice.repository.SavingsTransactionRepository;
import com.banklab.fdservice.time.BusinessTime;

import lombok.RequiredArgsConstructor;

/**
 * Savings accounts: opening (rate from Product &amp; Pricing, extras stacked), the per-customer limit,
 * staff approval of every new account, and every balance change. FD funding and FD payouts go through
 * {@link #debitForFd} / {@link #creditFromFd} inside the FD posting's own transaction, so the FD and
 * the savings balance always move together. Closing: the customer asks, then a bank officer or admin
 * closes the account (interest to date credited, any closing charge taken, the rest paid out) or declines.
 */
@Service
@RequiredArgsConstructor
public class SavingsAccountService {

    public static final String ACTIVE = "ACTIVE";
    public static final String PENDING_APPROVAL = "PENDING_APPROVAL";
    public static final String REJECTED = "REJECTED";
    public static final String CLOSED = "CLOSED";
    public static final String CLOSURE_REQUESTED = "CLOSURE_REQUESTED";
    /** Statuses that still earn interest: a closure request doesn't stop interest until the account is closed. */
    public static final List<String> EARNING = List.of(ACTIVE, CLOSURE_REQUESTED);
    public static final String PAYOUT_CASH = "CASH";
    public static final String PAYOUT_TRANSFER = "TRANSFER";
    private static final BigDecimal DAYS_IN_YEAR = BigDecimal.valueOf(365);
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    /** Statuses that don't count toward the per-customer limit. */
    private static final List<String> NOT_HELD = List.of(CLOSED, REJECTED);
    /** The customer service's status for a customer whose KYC has been verified. */
    private static final String KYC_VERIFIED = "ACTIVE";
    static final int AMOUNT_SCALE = 3;

    /** Who is calling: from the login token (the raw token is forwarded to the other services). */
    public record Caller(String username, String role, String token) {
        boolean isStaff() {
            return "BANK_OFFICER".equals(role) || "ADMIN".equals(role);
        }
    }

    private final SavingsAccountRepository accounts;
    private final SavingsTransactionRepository transactions;
    private final SavingsUpstreamClient upstream;
    private final BusinessClockService businessClock;
    private final FdAccountRepository fdAccounts;

    @Value("${savings.max-accounts-per-customer:5}")
    private int maxAccountsPerCustomer;

    @Value("${savings.senior-citizen-age:60}")
    private int seniorCitizenAge;

    @Value("${savings.super-senior-citizen-age:80}")
    private int superSeniorCitizenAge;

    @Value("${savings.product-code-prefix:SAV-}")
    private String productCodePrefix;

    @Value("${fd.account-number.default-branch-cd}")
    private String branchCd;

    /** CCY:amount pairs, e.g. "INR:500,USD:10"; empty means no closing charge. */
    @Value("${savings.closure-charges:}")
    private String closureCharges;

    @Value("${savings.closure-charge-months:12}")
    private int closureChargeMonths;

    // ------------------------------------------------------------------ customer actions

    /** The signed-in customer opens a savings account in their country's currency. */
    @Transactional
    public SavingsAccountView open(Caller caller) {
        if (!"CUSTOMER".equals(caller.role())) {
            throw new SavingsAccountException(HttpStatus.FORBIDDEN, "CUSTOMERS_ONLY",
                    "Customers open savings accounts themselves");
        }
        CustomerProfile profile = ownProfile(caller);
        if (!StringUtils.hasText(profile.currencyCode())) {
            throw new SavingsAccountException(HttpStatus.UNPROCESSABLE_ENTITY, "COUNTRY_REQUIRED",
                    "Set your country of origin in your profile first; it decides your account currency");
        }
        long open = accounts.countByCustIdAndStsNotIn(profile.custId(), NOT_HELD);
        if (open >= maxAccountsPerCustomer) {
            throw new SavingsAccountException(HttpStatus.CONFLICT, "MAX_ACCOUNTS_REACHED",
                    "You already have " + open + " savings accounts; the limit is " + maxAccountsPerCustomer);
        }

        LocalDate today = businessClock.currentBusinessDate();
        String currency = profile.currencyCode().toUpperCase(Locale.ROOT);
        SavingsRate rate = savingsRate(currency, eligibleCategories(profile, today), caller.token());

        SavingsAccount account = SavingsAccount.builder()
                .custId(profile.custId())
                .custNameSnap(profile.fullName())
                .prdCode(rate.productCode())
                .ccyCd(currency)
                .ccyDecimals(CurrencyDecimals.forCurrency(currency))
                .balance(BigDecimal.ZERO.setScale(AMOUNT_SCALE))
                .accruedIntAmt(BigDecimal.ZERO)
                .baseRt(rate.baseRate())
                .intRt(rate.effectiveRate())
                .rateExtras(describeExtras(rate))
                .sts(PENDING_APPROVAL) // every new account waits for a bank officer or admin
                .openDt(today)
                .build();
        account.stampAudit(caller.username(), "C");
        SavingsAccount saved = accounts.saveAndFlush(account);
        saved.setAcctNum(String.format("SB%s%07d", branchCd, saved.getSbaId()));
        return toView(saved);
    }

    /** The customer's own accounts (customer), or any customer's (staff, custId required). */
    @Transactional(readOnly = true)
    public SavingsSummary list(Caller caller, String custId) {
        CustomerProfile profile = caller.isStaff()
                ? upstream.customer(requireCustId(custId), caller.token())
                : ownProfile(caller);
        List<SavingsAccount> rows = accounts.findByCustIdOrderBySbaIdAsc(profile.custId());
        long open = rows.stream().filter(a -> !NOT_HELD.contains(a.getSts())).count();
        return new SavingsSummary(maxAccountsPerCustomer, open, rows.stream().map(this::toView).toList());
    }

    // ------------------------------------------------------------------ staff approval

    /** Every account waiting for approval, oldest first (bank officer / admin). */
    @Transactional(readOnly = true)
    public List<SavingsAccountView> pendingApproval(Caller caller) {
        requireStaff(caller, "Only bank staff can see accounts waiting for approval");
        return accounts.findByStsOrderBySbaIdAsc(PENDING_APPROVAL).stream().map(this::toView).toList();
    }

    /** A bank officer or admin activates a new account; the customer's KYC must already be verified. */
    @Transactional
    public SavingsAccountView approve(Caller caller, String acctNum) {
        requireStaff(caller, "Only a bank officer or admin can approve accounts");
        SavingsAccount account = lockPending(acctNum);
        CustomerProfile profile = upstream.customer(account.getCustId(), caller.token());
        if (!KYC_VERIFIED.equals(profile.status())) {
            throw new SavingsAccountException(HttpStatus.CONFLICT, "KYC_NOT_VERIFIED", "Verify customer "
                    + account.getCustId() + "'s KYC before approving " + account.getAcctNum());
        }
        decide(account, ACTIVE, null, caller);
        return toView(account);
    }

    /** A bank officer or admin turns down a new account, with a reason the customer will see. */
    @Transactional
    public SavingsAccountView reject(Caller caller, String acctNum, String reason) {
        requireStaff(caller, "Only a bank officer or admin can reject accounts");
        if (!StringUtils.hasText(reason)) {
            throw new SavingsAccountException(HttpStatus.BAD_REQUEST, "REASON_REQUIRED", "Give a reason for rejecting the account");
        }
        SavingsAccount account = lockPending(acctNum);
        decide(account, REJECTED, reason.trim(), caller);
        return toView(account);
    }

    @Transactional(readOnly = true)
    public SavingsAccountView get(Caller caller, String acctNum) {
        return toView(visibleAccount(caller, acctNum));
    }

    @Transactional(readOnly = true)
    public List<SavingsTransactionView> transactions(Caller caller, String acctNum) {
        SavingsAccount account = visibleAccount(caller, acctNum);
        return transactions.findBySbaIdOrderBySbtIdDesc(account.getSbaId()).stream()
                .map(t -> toView(t, account.getCcyDecimals())).toList();
    }

    /** Cash paid in at the branch; only a bank officer or admin can do this. */
    @Transactional
    public SavingsAccountView deposit(Caller caller, String acctNum, BigDecimal amount, String remarks) {
        requireStaff(caller, "Only bank staff can take deposits");
        SavingsAccount account = lock(acctNum);
        requireActive(account);
        post(account, "DEPOSIT", "C", requireAmount(account, amount), null,
                StringUtils.hasText(remarks) ? remarks : "Cash deposit", caller.username());
        return toView(account);
    }

    // ------------------------------------------------------------------ closing

    /**
     * The customer asks to close their own account. An account still waiting for approval is simply
     * cancelled; an active one waits for a bank officer or admin, and keeps earning interest until then.
     */
    @Transactional
    public SavingsAccountView requestClosure(Caller caller, String acctNum, String reason) {
        if (caller == null || !"CUSTOMER".equals(caller.role())) {
            throw new SavingsAccountException(HttpStatus.FORBIDDEN, "CUSTOMERS_ONLY",
                    "The account holder asks to close the account from the portal");
        }
        SavingsAccount account = lock(acctNum);
        if (!account.getCustId().equals(upstream.currentUser(caller.token()).custId())) {
            throw notFound(acctNum); // don't reveal that someone else's account exists
        }
        String why = StringUtils.hasText(reason) ? reason.trim() : null;
        LocalDate today = businessClock.currentBusinessDate();
        if (PENDING_APPROVAL.equals(account.getSts())) {
            account.setCloseRequestedDt(today);
            account.setCloseRequestReason(why);
            markClosed(account, caller.username(), today);
            return toView(account);
        }
        requireActive(account);
        requireNoActiveFds(account);
        account.setSts(CLOSURE_REQUESTED);
        account.setCloseRequestedDt(today);
        account.setCloseRequestReason(why);
        account.setCloseDeclineReason(null);
        account.stampAudit(caller.username(), "U");
        return toView(account);
    }

    /** Accounts whose holders asked to close them, oldest first (bank officer / admin). */
    @Transactional(readOnly = true)
    public List<SavingsAccountView> closureRequests(Caller caller) {
        requireStaff(caller, "Only bank staff can see closure requests");
        return accounts.findByStsOrderBySbaIdAsc(CLOSURE_REQUESTED).stream().map(this::toView).toList();
    }

    /**
     * A bank officer or admin closes the account: interest up to yesterday is credited, the closing charge
     * (if any) is taken, and what's left is paid out in cash or moved to another of the customer's active
     * accounts in the same currency. The balance ends at zero and the account is CLOSED for good.
     */
    @Transactional
    public SavingsAccountView close(Caller caller, String acctNum, String payout, String transferTo) {
        requireStaff(caller, "Only a bank officer or admin can close accounts");
        SavingsAccount account;
        SavingsAccount target = null;
        if (PAYOUT_TRANSFER.equals(payout) && StringUtils.hasText(transferTo) && StringUtils.hasText(acctNum)) {
            String source = acctNum.trim();
            String other = transferTo.trim();
            if (other.equals(source)) {
                throw new SavingsAccountException(HttpStatus.UNPROCESSABLE_ENTITY, "SAME_ACCOUNT",
                        "Move the balance to a different account than the one being closed");
            }
            // lock both rows in account-number order so two opposite transfers can't deadlock
            boolean sourceFirst = source.compareTo(other) < 0;
            SavingsAccount first = lock(sourceFirst ? source : other);
            SavingsAccount second = lock(sourceFirst ? other : source);
            account = sourceFirst ? first : second;
            target = sourceFirst ? second : first;
        } else {
            account = lock(acctNum);
        }
        if (!CLOSURE_REQUESTED.equals(account.getSts())) {
            throw new SavingsAccountException(HttpStatus.CONFLICT, "CLOSURE_NOT_REQUESTED", "Savings account "
                    + account.getAcctNum() + " is " + account.getSts() + "; the customer has to ask to close it first");
        }
        requireNoActiveFds(account);
        if (target != null) {
            requireOwnedSameCurrency(target, account.getCustId(), account.getCcyCd(), "receive the balance of");
            requireActive(target);
        }
        LocalDate today = businessClock.currentBusinessDate();
        String user = caller.username();

        // 1. interest earned up to the day before closing; a remainder below the minor unit is dropped
        accrueThrough(account, today.minusDays(1));
        BigDecimal interest = account.getAccruedIntAmt().setScale(account.getCcyDecimals(), RoundingMode.HALF_UP);
        if (interest.signum() > 0) {
            post(account, "INTEREST", "C", interest.setScale(AMOUNT_SCALE), null, "Interest up to closing", user);
        }
        account.setAccruedIntAmt(BigDecimal.ZERO);
        account.setLastIntCreditDt(today);

        // 2. the closing charge, never more than what's in the account
        BigDecimal charge = closureCharge(account, today).min(account.getBalance());
        if (charge.signum() > 0) {
            post(account, "CLOSURE_CHARGE", "D", charge.setScale(AMOUNT_SCALE), null,
                    "Charge for closing within " + closureChargeMonths + " months of opening", user);
        }

        // 3. pay out the rest
        BigDecimal rest = account.getBalance();
        if (rest.signum() > 0) {
            if (PAYOUT_CASH.equals(payout)) {
                post(account, "CLOSURE_CASH", "D", rest, null, "Balance paid out in cash on closing", user);
            } else if (target != null) {
                post(account, "TRANSFER_OUT", "D", rest, target.getAcctNum(), "Balance moved on closing", user);
                post(target, "TRANSFER_IN", "C", rest, account.getAcctNum(),
                        "Balance of closed account " + account.getAcctNum(), user);
            } else {
                throw new SavingsAccountException(HttpStatus.BAD_REQUEST, "PAYOUT_REQUIRED", "Savings account "
                        + account.getAcctNum() + " still has " + rest.setScale(account.getCcyDecimals(), RoundingMode.HALF_UP)
                        + " " + account.getCcyCd() + "; pay it out in cash or move it to another account");
            }
        }
        markClosed(account, user, today);
        return toView(account);
    }

    /** A bank officer or admin turns down a closure request, with a reason; the account is active again. */
    @Transactional
    public SavingsAccountView declineClosure(Caller caller, String acctNum, String reason) {
        requireStaff(caller, "Only a bank officer or admin can decline closure requests");
        if (!StringUtils.hasText(reason)) {
            throw new SavingsAccountException(HttpStatus.BAD_REQUEST, "REASON_REQUIRED", "Give a reason for declining");
        }
        SavingsAccount account = lock(acctNum);
        if (!CLOSURE_REQUESTED.equals(account.getSts())) {
            throw new SavingsAccountException(HttpStatus.CONFLICT, "CLOSURE_NOT_REQUESTED", "Savings account "
                    + account.getAcctNum() + " is " + account.getSts() + ", with no closure request to decline");
        }
        account.setSts(ACTIVE);
        account.setCloseDeclineReason(reason.trim());
        account.stampAudit(caller.username(), "U");
        return toView(account);
    }

    /** The closing charge in this account's currency, if it is closed within the charge period of opening. */
    BigDecimal closureCharge(SavingsAccount account, LocalDate today) {
        if (!today.isBefore(account.getOpenDt().plusMonths(closureChargeMonths))) {
            return BigDecimal.ZERO;
        }
        BigDecimal charge = parseCharges(closureCharges).get(account.getCcyCd().toUpperCase(Locale.ROOT));
        return charge == null ? BigDecimal.ZERO : charge.setScale(account.getCcyDecimals(), RoundingMode.HALF_UP);
    }

    /** "INR:500, USD:10" -> {INR=500, USD=10}. */
    static Map<String, BigDecimal> parseCharges(String spec) {
        if (!StringUtils.hasText(spec)) return Map.of();
        return java.util.Arrays.stream(spec.split(",")).map(String::trim).filter(StringUtils::hasText)
                .map(pair -> pair.split(":"))
                .collect(Collectors.toMap(p -> p[0].trim().toUpperCase(Locale.ROOT), p -> new BigDecimal(p[1].trim())));
    }

    private void markClosed(SavingsAccount account, String user, LocalDate today) {
        account.setSts(CLOSED);
        account.setClosedBy(user);
        account.setClosedDt(today);
        account.stampAudit(user, "U");
    }

    /** An account that receives an active FD's payouts can't close: they would have nowhere to go. */
    private void requireNoActiveFds(SavingsAccount account) {
        List<String> fds = fdAccounts.findByPayoutSavingsAcctAndSts(account.getAcctNum(), AccountStatus.ACTIVE.name())
                .stream().map(FdAccount::getAcctNum).toList();
        if (!fds.isEmpty()) {
            throw new SavingsAccountException(HttpStatus.CONFLICT, "ACCOUNT_LINKED_TO_FD", "Savings account "
                    + account.getAcctNum() + " receives payouts from active fixed deposit(s) " + String.join(", ", fds)
                    + "; it can be closed once they have matured or been withdrawn");
        }
    }

    // ------------------------------------------------------------------ FD integration

    /**
     * Checks an account can receive this customer's FD payouts, or picks their first active account in
     * that currency when none is named. Returns null only if the customer has no such account.
     */
    @Transactional(readOnly = true)
    public String resolvePayoutAccount(String acctNum, String custId, String currency) {
        if (!StringUtils.hasText(acctNum)) {
            return accounts.findByCustIdOrderBySbaIdAsc(custId).stream()
                    .filter(a -> ACTIVE.equals(a.getSts()) && a.getCcyCd().equalsIgnoreCase(currency))
                    .map(SavingsAccount::getAcctNum).findFirst().orElse(null);
        }
        SavingsAccount account = accounts.findByAcctNum(acctNum.trim()).orElseThrow(() -> notFound(acctNum));
        requireOwnedSameCurrency(account, custId, currency, "receive payouts from");
        requireActive(account);
        return account.getAcctNum();
    }

    /**
     * The checks {@link #debitForFd} makes, without taking the money: used when a customer asks to open an FD.
     * The balance is checked again at approval, when the principal is actually debited.
     */
    @Transactional(readOnly = true)
    public void checkCanFundFd(String acctNum, String custId, BigDecimal amount, String currency) {
        if (!StringUtils.hasText(acctNum)) {
            throw new SavingsAccountException(HttpStatus.BAD_REQUEST, "ACCOUNT_REQUIRED", "A savings account number is required");
        }
        requireCanFund(accounts.findByAcctNum(acctNum.trim()).orElseThrow(() -> notFound(acctNum)), custId, amount, currency);
    }

    private static BigDecimal requireCanFund(SavingsAccount account, String custId, BigDecimal amount, String currency) {
        requireOwnedSameCurrency(account, custId, currency, "fund");
        requireActive(account);
        BigDecimal value = requireAmount(account, amount);
        if (account.getBalance().compareTo(value) < 0) {
            throw new SavingsAccountException(HttpStatus.CONFLICT, "INSUFFICIENT_BALANCE", "Savings account "
                    + account.getAcctNum() + " has " + account.getBalance().setScale(account.getCcyDecimals(), RoundingMode.HALF_UP)
                    + " " + account.getCcyCd() + "; the FD needs " + value.setScale(account.getCcyDecimals(), RoundingMode.HALF_UP));
        }
        return value;
    }

    /**
     * Takes an FD's principal out of the customer's savings account. A customer may only use their own
     * account; staff may use any account that belongs to the FD's customer.
     */
    @Transactional
    public void debitForFd(Caller caller, String acctNum, String custId, BigDecimal amount, String currency,
            String fdAcctNum) {
        if (caller == null) {
            throw new SavingsAccountException(HttpStatus.UNAUTHORIZED, "LOGIN_REQUIRED",
                    "Sign in to fund an FD from a savings account");
        }
        if (!caller.isStaff() && !custId.equals(upstream.currentUser(caller.token()).custId())) {
            throw new SavingsAccountException(HttpStatus.FORBIDDEN, "NOT_YOUR_ACCOUNT",
                    "You can only fund your own FD from your own savings account");
        }
        SavingsAccount account = lock(acctNum);
        BigDecimal value = requireCanFund(account, custId, amount, currency);
        post(account, "FD_FUNDING", "D", value, fdAcctNum, "Fixed deposit " + fdAcctNum + " opened", caller.username());
    }

    /** Credits an FD payout (interest, maturity amount or premature withdrawal) to the linked savings account. */
    @Transactional
    public void creditFromFd(String acctNum, BigDecimal amount, String type, String fdAcctNum, String remarks,
            String userId) {
        SavingsAccount account = lock(acctNum);
        post(account, type, "C", amount.setScale(AMOUNT_SCALE, RoundingMode.UNNECESSARY), fdAcctNum, remarks, userId);
    }

    // ------------------------------------------------------------------ interest (called by EOD)

    /**
     * Adds interest on the current balance for every day from the last accrual up to and including
     * {@code through} (daily product, rate / 365). Does nothing if already accrued that far.
     */
    void accrueThrough(SavingsAccount account, LocalDate through) {
        LocalDate from = account.getLastAccrualDt() == null ? account.getOpenDt() : account.getLastAccrualDt().plusDays(1);
        if (from.isAfter(through)) {
            return;
        }
        long days = from.datesUntil(through.plusDays(1)).count();
        BigDecimal interest = account.getBalance().multiply(account.getIntRt()).multiply(BigDecimal.valueOf(days))
                .divide(HUNDRED.multiply(DAYS_IN_YEAR), 6, RoundingMode.HALF_UP);
        account.setAccruedIntAmt(account.getAccruedIntAmt().add(interest));
        account.setLastAccrualDt(through);
    }

    /** Posts a quarterly interest credit; the rounded-off remainder stays in the accrual for next time. */
    @Transactional
    public void creditInterest(SavingsAccount account, LocalDate businessDate) {
        BigDecimal credit = account.getAccruedIntAmt().setScale(account.getCcyDecimals(), RoundingMode.HALF_UP);
        if (credit.signum() > 0) {
            post(account, "INTEREST", "C", credit.setScale(AMOUNT_SCALE), null,
                    "Interest credited for the quarter ending " + businessDate, FdLedgerService.BATCH_USER);
            account.setAccruedIntAmt(account.getAccruedIntAmt().subtract(credit));
        }
        account.setLastIntCreditDt(businessDate);
    }

    // ------------------------------------------------------------------ helpers

    /** Categories decided by facts on the profile (gender, date of birth); a staff-set category never grants them. */
    private static final Set<String> FACT_BASED = Set.of("WOMEN", "SENIOR_CITIZEN", "SUPER_SENIOR");
    /** The customer module's "no category"; it earns no extra. */
    private static final Set<String> NO_EXTRA = Set.of("", "REGULAR", "GENERAL");

    /**
     * Who qualifies for which category extra, always from the customer's profile (category rates spec 1.1):
     * WOMEN when the gender is FEMALE; SENIOR_CITIZEN from age {@code savings.senior-citizen-age} (60) and
     * SUPER_SENIOR from age {@code savings.super-senior-citizen-age} (80) on {@code asOf}, by date of birth only;
     * any other category (EMPLOYEE, MILITARY, PREMIUM_USER, ...) when staff set it as the profile's category.
     * Which extras are actually paid, and how they stack, is product-service's rule (RateStacking).
     */
    List<String> eligibleCategories(CustomerProfile profile, LocalDate asOf) {
        Set<String> codes = new LinkedHashSet<>();
        if ("FEMALE".equalsIgnoreCase(profile.gender())) codes.add("WOMEN");
        if (profile.dateOfBirth() != null) {
            int age = Period.between(profile.dateOfBirth(), asOf).getYears();
            if (age >= seniorCitizenAge) codes.add("SENIOR_CITIZEN");
            if (age >= superSeniorCitizenAge) codes.add("SUPER_SENIOR");
        }
        String category = profile.custCategoryCode() == null ? "" : profile.custCategoryCode().trim().toUpperCase(Locale.ROOT);
        if (!NO_EXTRA.contains(category) && !FACT_BASED.contains(category)) codes.add(category);
        return List.copyOf(codes);
    }

    /**
     * The categories of the customer an FD is priced for. A customer always gets their OWN profile (custId is
     * ignored); staff name the customer. Without a signed-in caller (internal use) nothing beyond GENERAL applies.
     */
    public List<String> eligibleCategoriesFor(Caller caller, String custId, LocalDate asOf) {
        if (caller == null) return List.of();
        CustomerProfile profile = caller.isStaff()
                ? upstream.customer(requireCustId(custId), caller.token())
                : ownProfile(caller);
        return eligibleCategories(profile, asOf);
    }

    /** The categories {@code custId} has on {@code asOf}, read with no user behind it (the maturity batch). */
    public List<String> eligibleCategoriesForBatch(String custId, LocalDate asOf) {
        return eligibleCategories(upstream.customerInternal(custId), asOf);
    }

    /** The custId of the caller's own profile (customer), or the custId staff gave. */
    public String custIdFor(Caller caller, String custId) {
        return caller.isStaff() ? requireCustId(custId) : ownProfile(caller).custId();
    }

    private SavingsRate savingsRate(String currency, List<String> categories, String token) {
        try {
            return upstream.savingsRate(productCodePrefix + currency, categories, token);
        } catch (UpstreamServiceException e) {
            if (e.getReason() == UpstreamServiceException.Reason.NOT_FOUND) {
                throw new SavingsAccountException(HttpStatus.UNPROCESSABLE_ENTITY, "CURRENCY_NOT_OFFERED",
                        "The bank does not offer savings accounts in " + currency + " yet");
            }
            throw e;
        }
    }

    private static String describeExtras(SavingsRate rate) {
        if (rate.extras() == null || rate.extras().isEmpty()) return null;
        return rate.extras().entrySet().stream()
                .map(e -> e.getKey() + " +" + e.getValue().stripTrailingZeros().toPlainString())
                .collect(Collectors.joining(", "));
    }

    private CustomerProfile ownProfile(Caller caller) {
        try {
            return upstream.ownProfile(caller.token());
        } catch (UpstreamServiceException e) {
            if (e.getReason() == UpstreamServiceException.Reason.NOT_FOUND) {
                throw new SavingsAccountException(HttpStatus.CONFLICT, "PROFILE_REQUIRED",
                        "Complete your customer profile before opening a savings account");
            }
            throw e;
        }
    }

    private static void requireStaff(Caller caller, String message) {
        if (caller == null || !caller.isStaff()) {
            throw new SavingsAccountException(HttpStatus.FORBIDDEN, "STAFF_ONLY", message);
        }
    }

    private SavingsAccount lockPending(String acctNum) {
        SavingsAccount account = lock(acctNum);
        if (!PENDING_APPROVAL.equals(account.getSts())) {
            throw new SavingsAccountException(HttpStatus.CONFLICT, "NOT_PENDING_APPROVAL", "Savings account "
                    + account.getAcctNum() + " is " + account.getSts() + ", not waiting for approval");
        }
        return account;
    }

    private void decide(SavingsAccount account, String status, String reason, Caller caller) {
        account.setSts(status);
        account.setDecidedBy(caller.username());
        account.setDecidedDt(businessClock.currentBusinessDate());
        account.setRejectReason(reason);
        account.stampAudit(caller.username(), "U");
    }

    private SavingsAccount visibleAccount(Caller caller, String acctNum) {
        SavingsAccount account = accounts.findByAcctNum(acctNum).orElseThrow(() -> notFound(acctNum));
        if (!caller.isStaff() && !account.getCustId().equals(upstream.currentUser(caller.token()).custId())) {
            throw notFound(acctNum); // don't reveal that someone else's account exists
        }
        return account;
    }

    private SavingsAccount lock(String acctNum) {
        if (!StringUtils.hasText(acctNum)) {
            throw new SavingsAccountException(HttpStatus.BAD_REQUEST, "ACCOUNT_REQUIRED", "A savings account number is required");
        }
        return accounts.lockByAcctNum(acctNum.trim()).orElseThrow(() -> notFound(acctNum));
    }

    private static void requireOwnedSameCurrency(SavingsAccount account, String custId, String currency, String action) {
        if (!account.getCustId().equals(custId)) {
            throw new SavingsAccountException(HttpStatus.UNPROCESSABLE_ENTITY, "NOT_CUSTOMERS_ACCOUNT",
                    "Savings account " + account.getAcctNum() + " does not belong to customer " + custId);
        }
        if (!account.getCcyCd().equalsIgnoreCase(currency)) {
            throw new SavingsAccountException(HttpStatus.UNPROCESSABLE_ENTITY, "CURRENCY_MISMATCH",
                    "A " + account.getCcyCd() + " savings account cannot " + action + " an FD in " + currency
                            + "; use a savings account in the same currency");
        }
    }

    private static void requireActive(SavingsAccount account) {
        if (!ACTIVE.equals(account.getSts())) {
            throw new SavingsAccountException(HttpStatus.CONFLICT, "ACCOUNT_NOT_ACTIVE", "Savings account "
                    + account.getAcctNum() + " is " + account.getSts()
                    + (PENDING_APPROVAL.equals(account.getSts()) ? " (waiting for a bank officer to approve it)" : ""));
        }
    }

    /** Positive, and no finer than the currency's ISO 4217 minor unit (e.g. no paise below 0.01, no fils below 0.001). */
    private static BigDecimal requireAmount(SavingsAccount account, BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new SavingsAccountException(HttpStatus.BAD_REQUEST, "INVALID_AMOUNT", "Amount must be positive");
        }
        if (amount.stripTrailingZeros().scale() > account.getCcyDecimals()) {
            throw new SavingsAccountException(HttpStatus.BAD_REQUEST, "INVALID_AMOUNT", account.getCcyCd()
                    + " amounts can have at most " + account.getCcyDecimals() + " decimal place(s)");
        }
        return amount.setScale(AMOUNT_SCALE);
    }

    private static String requireCustId(String custId) {
        if (!StringUtils.hasText(custId)) {
            throw new SavingsAccountException(HttpStatus.BAD_REQUEST, "CUST_ID_REQUIRED", "custId is required");
        }
        return custId.trim();
    }

    private static SavingsAccountException notFound(String acctNum) {
        return new SavingsAccountException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Savings account not found: " + acctNum);
    }

    private void post(SavingsAccount account, String type, String drCr, BigDecimal amount, String ref, String remarks,
            String userId) {
        BigDecimal before = account.getBalance();
        BigDecimal after = "C".equals(drCr) ? before.add(amount) : before.subtract(amount);
        SavingsTransaction txn = SavingsTransaction.builder()
                .sbaId(account.getSbaId())
                .txnTyp(type)
                .drCr(drCr)
                .amt(amount)
                .balBefore(before)
                .balAfter(after)
                .ccyCd(account.getCcyCd())
                .txnDt(businessClock.currentBusinessDate())
                .txnTs(BusinessTime.now())
                .ref(ref)
                .remarks(remarks)
                .build();
        txn.stampAudit(userId, "C");
        transactions.save(txn);
        account.setBalance(after);
        account.stampAudit(userId, "U");
    }

    private SavingsAccountView toView(SavingsAccount a) {
        int dp = a.getCcyDecimals();
        return new SavingsAccountView(a.getAcctNum(), a.getCustId(), a.getCustNameSnap(), a.getPrdCode(), a.getCcyCd(),
                dp, a.getBalance().setScale(dp, RoundingMode.HALF_UP),
                a.getAccruedIntAmt().setScale(dp, RoundingMode.HALF_UP), a.getBaseRt(), a.getIntRt(),
                a.getRateExtras(), a.getSts(), a.getOpenDt(), a.getLastIntCreditDt(), a.getDecidedBy(), a.getDecidedDt(),
                a.getRejectReason(), a.getCloseRequestedDt(), a.getCloseRequestReason(), a.getCloseDeclineReason(),
                a.getClosedBy(), a.getClosedDt());
    }

    private static SavingsTransactionView toView(SavingsTransaction t, int dp) {
        return new SavingsTransactionView(t.getSbtId(), t.getTxnTyp(), t.getDrCr(), t.getAmt().setScale(dp, RoundingMode.HALF_UP),
                t.getBalBefore().setScale(dp, RoundingMode.HALF_UP), t.getBalAfter().setScale(dp, RoundingMode.HALF_UP),
                t.getCcyCd(), t.getTxnDt(), t.getTxnTs(), t.getRef(), t.getRemarks());
    }
}

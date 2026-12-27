package com.banklab.fdservice.service;

import com.banklab.fdservice.client.NotificationClient;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.banklab.fdservice.client.CustomerDto;
import com.banklab.fdservice.client.CustomerServiceClient;
import com.banklab.fdservice.client.ProductDetails;
import com.banklab.fdservice.client.ProductPricingClient;
import com.banklab.fdservice.client.ProductPricingClientException;
import com.banklab.fdservice.client.StackedRate;
import com.banklab.fdservice.client.UpstreamServiceException.Reason;
import com.banklab.fdservice.dto.AccountStatus;
import com.banklab.fdservice.dto.AssignRoleRequest;
import com.banklab.fdservice.dto.CreateFdAccountRequest;
import com.banklab.fdservice.dto.FundingSource;
import com.banklab.fdservice.dto.InterestFrequency;
import com.banklab.fdservice.dto.InterestType;
import com.banklab.fdservice.dto.MaturityInstruction;
import com.banklab.fdservice.dto.RoleType;
import com.banklab.fdservice.entity.FdAccount;
import com.banklab.fdservice.entity.FdAccountRole;
import com.banklab.fdservice.repository.FdAccountRepository;
import com.banklab.fdservice.repository.FdAccountRoleRepository;

import lombok.RequiredArgsConstructor;

/**
 * Orchestrates FD account creation (openapi createFdAccount): resolves
 * customer/product/rate/category against Groups 1 and 2, mints the account
 * number, computes maturity date and the quoted maturity amount, and persists the
 * account, its initial role(s) and the initial DEPOSIT posting in one transaction.
 */
@Service
@RequiredArgsConstructor
public class FdAccountService {

    private final ProductPricingClient productPricingClient;
    private final CustomerServiceClient customerServiceClient;
    private final AccountNumberGenerator accountNumberGenerator;
    private final FdAccountRepository accountRepository;
    private final FdAccountRoleRepository roleRepository;
    private final BusinessClockService businessClockService;
    private final InterestCalculator interestCalculator;
    private final FdLedgerService ledgerService;
    private final SavingsAccountService savingsAccountService;
    private final NotificationClient notifications;

    @Value("${fd.account-number.default-branch-cd}")
    private String defaultBranchCd;

    @Value("${fd.interest.default-interest-type}")
    private InterestType defaultInterestType;

    @Value("${fd.interest.day-count-convention}")
    private String defaultDayCountConvention;

    @Transactional
    public com.banklab.fdservice.dto.FdAccount createAccount(CreateFdAccountRequest request) {
        return createAccount(request, null);
    }

    /**
     * Books the FD. With fundingSource SAVINGS the principal is debited from the chosen savings
     * account in this same transaction (so either both happen or neither); caller is the signed-in
     * user, needed for that debit. Payouts are linked to a savings account in the FD's currency.
     */
    @Transactional
    public com.banklab.fdservice.dto.FdAccount createAccount(CreateFdAccountRequest request,
            SavingsAccountService.Caller caller) {
        BookingTerms terms = resolveTerms(request, caller);
        CustomerDto customer = terms.customer();
        ProductDetails product = terms.product();
        String currency = terms.currency();
        LocalDate openDt = terms.openDt();
        StackedRate rate = terms.rate();

        String accountNumber = accountNumberGenerator.generate(defaultBranchCd);
        LocalDate matDt = openDt.plusMonths(request.tenureMonths());

        FdAccount account = buildAccount(request, accountNumber, customer, product, rate, currency, openDt, matDt);
        account.setMatAmt(quoteMaturityAmount(account));
        boolean fromSavings = request.fundingSource() == FundingSource.SAVINGS;
        if (fromSavings && !StringUtils.hasText(request.fundingAccountNum())) {
            throw new SavingsAccountException(HttpStatus.BAD_REQUEST, "FUNDING_ACCOUNT_REQUIRED",
                    "Choose the savings account to fund the FD from");
        }
        account.setFundingSource(fromSavings ? FundingSource.SAVINGS.name() : FundingSource.EXTERNAL.name());
        account.setFundingSavingsAcct(fromSavings ? request.fundingAccountNum().trim() : null);
        account.setPayoutSavingsAcct(savingsAccountService.resolvePayoutAccount(
                request.payoutAccountNum(), request.custId(), account.getCcyCd()));
        account.stampAudit(FdLedgerService.API_USER, "C");

        // saveAndFlush: FD_TRANSACTIONS.FDA_ID is an enforced FK, so the account row must
        // be in the database before the DEPOSIT row's identity insert runs.
        FdAccount savedAccount = accountRepository.saveAndFlush(account);
        roleRepository.saveAll(buildRoles(savedAccount.getFdaId(), request.initialRoles(), openDt));
        if (fromSavings) {
            savingsAccountService.debitForFd(caller, savedAccount.getFundingSavingsAcct(), request.custId(),
                    savedAccount.getPrincipalAmt(), savedAccount.getCcyCd(), accountNumber);
        }
        ledgerService.postDeposit(savedAccount, openDt, UUID.randomUUID(), FdLedgerService.API_USER);
        notifications.notifySafely(savedAccount.getCustId(), "FDOPEN-" + savedAccount.getFdaId(),
                "Your fixed deposit is open",
                "Fixed deposit " + savedAccount.getAcctNum() + " was opened for " + savedAccount.getPrincipalAmt().toPlainString()
                        + " " + savedAccount.getCcyCd() + ", maturing on " + savedAccount.getMatDt() + ".");

        return FdAccountMapper.toResponse(savedAccount);
    }

    /** What booking resolves from the request before anything is written. */
    private record BookingTerms(CustomerDto customer, ProductDetails product, String currency, LocalDate openDt,
            StackedRate rate) {
    }

    /**
     * The rate is never taken from the request (rateId / categoryCd are ignored): it is the product's GENERAL rate
     * plus the extra of every category the customer's profile qualifies them for, stacked and capped at MAX_RATE by
     * product-service, on the business date. caller decides whose profile: a customer's own, or the one staff name.
     */
    private BookingTerms resolveTerms(CreateFdAccountRequest request, SavingsAccountService.Caller caller) {
        CustomerDto customer = resolveCustomer(request.custId());
        ProductDetails product = resolveProduct(request.productCode());
        String currency = resolveCurrency(request.currencyCode(), product);
        validatePrincipalPrecision(request.principal(), currency);
        // Business date, not the wall clock (ERD P4) — keeps booking consistent with batch time travel.
        LocalDate openDt = businessClockService.currentBusinessDate();
        requireActive(product);
        requireWithinProductLimits(request.principal(), product);
        StackedRate rate = stackedRate(caller, request.custId(), request.productCode(), request.principal(),
                request.tenureMonths(), openDt);
        validateRoleCardinality(request.initialRoles());
        return new BookingTerms(customer, product, currency, openDt, rate);
    }

    /** The customer's categories (from their profile) priced by product-service on {@code asOf}. */
    StackedRate stackedRate(SavingsAccountService.Caller caller, String custId, String productCode, BigDecimal principal,
            int tenureMonths, LocalDate asOf) {
        return price(productCode, savingsAccountService.eligibleCategoriesFor(caller, custId, asOf), principal,
                tenureMonths, asOf);
    }

    /** product-service's stacked rate; "no rate fits" becomes 422 RATE_NOT_AVAILABLE. */
    StackedRate price(String productCode, List<String> categories, BigDecimal principal, int tenureMonths, LocalDate asOf) {
        try {
            return productPricingClient.getStackedRate(productCode, categories, principal, tenureMonths, asOf);
        } catch (ProductPricingClientException e) {
            if (e.getReason() == Reason.NOT_FOUND) {
                throw new ProductTermsException("RATE_NOT_AVAILABLE", "Product " + productCode + " has no rate for "
                        + principal.toPlainString() + " over " + tenureMonths + " months on " + asOf);
            }
            throw e;
        }
    }

    /** What GET /fd-accounts/rate-quote returns: the worked-out rate and how it was made up. */
    public record RateQuote(String custId, String productCode, BigDecimal principal, int tenureMonths, LocalDate asOf,
            String baseRateId, BigDecimal baseRate, java.util.Map<String, BigDecimal> extras, BigDecimal uncappedRate,
            BigDecimal maxRate, boolean maxRateApplied, BigDecimal effectiveRate) {
    }

    /**
     * The rate a customer would get today: for a customer, their own (custId ignored); staff name the customer.
     * Feeds the Open FD page, so the customer sees the rate before asking for the FD.
     */
    @Transactional(readOnly = true)
    public RateQuote quoteRate(SavingsAccountService.Caller caller, String custId, String productCode,
            BigDecimal principal, int tenureMonths) {
        if (caller == null) {
            throw new SavingsAccountException(HttpStatus.UNAUTHORIZED, "LOGIN_REQUIRED", "Sign in to see FD rates");
        }
        if (principal == null || principal.signum() <= 0 || tenureMonths <= 0) {
            throw new SavingsAccountException(HttpStatus.BAD_REQUEST, "INVALID_QUOTE",
                    "principal and tenureMonths must be positive");
        }
        String whose = savingsAccountService.custIdFor(caller, custId);
        LocalDate asOf = businessClockService.currentBusinessDate();
        StackedRate rate = stackedRate(caller, whose, productCode, principal, tenureMonths, asOf);
        return new RateQuote(whose, productCode.trim().toUpperCase(Locale.ROOT), principal, tenureMonths, asOf,
                rate.baseRateId(), rate.baseRate(), rate.extras(), rate.uncappedRate(), rate.maxRate(),
                rate.maxRateApplied(), rate.effectiveRate());
    }

    /**
     * Runs every check booking would run, without booking anything: product and rate rules, interest terms, roles, and
     * (for SAVINGS funding) that the account is the customer's own, ACTIVE, in the FD's currency and holds
     * the principal. Used when a customer asks to open an FD; booking itself happens when staff approve it.
     */
    @Transactional(readOnly = true)
    public StackedRate checkBookable(CreateFdAccountRequest request, SavingsAccountService.Caller caller) {
        BookingTerms terms = resolveTerms(request, caller);
        // Interest terms too (e.g. COMPOUND needs a compounding frequency from the request or the product):
        // an unsaved account with no number, quoted the way booking quotes it.
        quoteMaturityAmount(buildAccount(request, null, terms.customer(), terms.product(), terms.rate(), terms.currency(),
                terms.openDt(), terms.openDt().plusMonths(request.tenureMonths())));
        if (request.fundingSource() == FundingSource.SAVINGS) {
            if (!StringUtils.hasText(request.fundingAccountNum())) {
                throw new SavingsAccountException(HttpStatus.BAD_REQUEST, "FUNDING_ACCOUNT_REQUIRED",
                        "Choose the savings account to fund the FD from");
            }
            savingsAccountService.checkCanFundFd(request.fundingAccountNum(), request.custId(), request.principal(),
                    terms.currency());
        }
        savingsAccountService.resolvePayoutAccount(request.payoutAccountNum(), request.custId(), terms.currency());
        return terms.rate();
    }

    private CustomerDto resolveCustomer(String custId) {
        return customerServiceClient.getCustomer(custId);
    }

    private ProductDetails resolveProduct(String productCode) {
        return productPricingClient.getProduct(productCode);
    }

    private static void requireActive(ProductDetails product) {
        if (StringUtils.hasText(product.status()) && !"ACTIVE".equalsIgnoreCase(product.status())) {
            throw new ProductTermsException("PRODUCT_NOT_ACTIVE",
                    "Product " + product.productCode() + " is " + product.status() + ", not open for new deposits");
        }
    }

    private static void requireWithinProductLimits(BigDecimal principal, ProductDetails product) {
        if (outside(principal, product.minAmount(), product.maxAmount())) {
            throw new ProductTermsException("PRINCIPAL_OUT_OF_RANGE", "principal " + principal.toPlainString()
                    + " is outside the limits of product " + product.productCode()
                    + limits(product.minAmount(), product.maxAmount()));
        }
    }

    private static boolean outside(BigDecimal amount, BigDecimal min, BigDecimal max) {
        return (min != null && amount.compareTo(min) < 0) || (max != null && amount.compareTo(max) > 0);
    }

    private static String limits(BigDecimal min, BigDecimal max) {
        return " (min " + (min == null ? "none" : min.toPlainString())
                + ", max " + (max == null ? "none" : max.toPlainString()) + ")";
    }

    /**
     * Group 2's default instruction is free text (e.g. RENEW_PRINCIPAL); our enum is
     * PAYOUT / RENEW, so any RENEW_* variant books as RENEW.
     */
    private static String maturityInstruction(String productDefault) {
        if (!StringUtils.hasText(productDefault)) {
            return null;
        }
        String value = productDefault.trim().toUpperCase(Locale.ROOT);
        if (value.startsWith(MaturityInstruction.RENEW.name())) {
            return MaturityInstruction.RENEW.name();
        }
        if (value.equals(MaturityInstruction.PAYOUT.name())) {
            return value;
        }
        throw new ProductTermsException("UNKNOWN_MATURITY_INSTRUCTION", "Product default maturity instruction "
                + productDefault + " is neither PAYOUT nor RENEW; choose one in the request");
    }

    /**
     * The FD is booked in the product's currency. currencyCode may be omitted or
     * repeat it (any case); a different currency is rejected before anything is minted.
     */
    private static String resolveCurrency(String requested, ProductDetails product) {
        String productCurrency = product.currency();
        if (!StringUtils.hasText(productCurrency)) {
            return requested;
        }
        if (StringUtils.hasText(requested) && !requested.trim().equalsIgnoreCase(productCurrency)) {
            throw new CurrencyMismatchException(product.productCode(), productCurrency, requested.trim());
        }
        return productCurrency;
    }

    /**
     * The principal must fit the currency's minor units and FDA_PRINCIPAL_AMT's
     * DECIMAL(19,3) — otherwise MySQL silently rounds the stored amount while the
     * maturity quote was computed on the unrounded one. Three decimals is the widest
     * minor unit in use (KWD/JOD/BHD/OMR), so the currency is what actually binds.
     */
    private static void validatePrincipalPrecision(BigDecimal principal, String currency) {
        int allowed = Math.min(CurrencyDecimals.forCurrency(currency), PRINCIPAL_COLUMN_SCALE);
        if (principal.stripTrailingZeros().scale() > allowed) {
            throw new InvalidPrincipalException("principal " + principal.toPlainString() + " has more than "
                    + allowed + " decimal place(s) allowed for " + currency);
        }
    }

    private static final int PRINCIPAL_COLUMN_SCALE = 3;

    private void validateRoleCardinality(List<AssignRoleRequest> initialRoles) {
        requireAtMostOne(initialRoles, RoleType.GUARANTOR);
        requireAtMostOne(initialRoles, RoleType.GUARDIAN);
    }

    private void requireAtMostOne(List<AssignRoleRequest> roles, RoleType roleType) {
        long count = roles.stream().filter(role -> role.roleType() == roleType).count();
        if (count > 1) {
            throw new RoleCardinalityViolationException(roleType);
        }
    }

    /**
     * FDA_MAT_AMT quoted at booking with the same calculator the batch uses, so the
     * maturity payout matches the quote. A rate row without an effective rate fails
     * here (InterestTerms rejects a null rate → 422) before anything is saved.
     */
    private BigDecimal quoteMaturityAmount(FdAccount account) {
        InterestTerms terms = InterestTerms.fromAccount(account, defaultInterestType);
        return interestCalculator.calculate(account.getPrincipalAmt(), terms, account.getValueDt(), account.getMatDt())
                .maturityValue();
    }

    private FdAccount buildAccount(CreateFdAccountRequest request, String accountNumber, CustomerDto customer,
            ProductDetails product, StackedRate rate, String currency, LocalDate openDt, LocalDate matDt) {
        return FdAccount.builder()
                .fdaId(UUID.randomUUID())
                .acctNum(accountNumber)
                .custId(request.custId())
                .prdCode(request.productCode())
                // the GENERAL row the rate was built on, and every category extra applied
                .rateId(rate.baseRateId())
                .categoryCd(rate.categoryCodes())
                .ccyCd(currency)
                .ccyDecimals(CurrencyDecimals.forCurrency(currency))
                .principalAmt(request.principal())
                .principalBal(request.principal())
                .accruedIntAmt(BigDecimal.ZERO)
                .intRt(rate.effectiveRate())
                .intTyp(resolveInterestType(request, product).name())
                .compoundFreq(frequency(firstNonBlank(request.compoundingFreq(), product.defaultCompoundingFrequency())))
                .payoutFreq(frequency(firstNonBlank(request.payoutFreq(), product.defaultPayoutFrequency())))
                .dayCountConv(DayCountConvention.fromCode(defaultDayCountConvention).code())
                .tenureMonths(request.tenureMonths())
                .openDt(openDt)
                .valueDt(openDt)
                .matDt(matDt)
                .matInstruction(request.maturityInstruction() != null
                        ? request.maturityInstruction().name()
                        : maturityInstruction(product.defaultMaturityInstruction()))
                .sts(AccountStatus.ACTIVE.name())
                .custNameSnap(customer.fullName())
                .prdNameSnap(product.productName())
                .efctvDt(openDt)
                .build();
    }

    /**
     * FDA_INT_TYP precedence: the request, then the product's default from Group 2,
     * then fd.interest.default-interest-type. An unknown product value is a 422.
     */
    private InterestType resolveInterestType(CreateFdAccountRequest request, ProductDetails product) {
        if (request.interestType() != null) {
            return request.interestType();
        }
        return InterestTerms.parseInterestType(product.defaultInterestType(), defaultInterestType);
    }

    /** Validates a frequency at booking so a typo is a 422 now, not a skipped account in tonight's batch. */
    private static String frequency(String value) {
        InterestFrequency parsed = InterestFrequency.parse(value);
        return parsed == null ? null : parsed.name();
    }

    private List<FdAccountRole> buildRoles(UUID fdaId, List<AssignRoleRequest> initialRoles, LocalDate efctvDt) {
        // Collectors.toList(), not Stream.toList() — Lombok's @SuperBuilder.builder()
        // returns a wildcard-bounded builder type, and only the explicit List<FdAccountRole>
        // target type here (via Collectors.<T>toList() inference) resolves the wildcard
        // capture cleanly; Stream.toList() infers too early and fails to compile.
        return initialRoles.stream()
                .map(role -> FdAccountRole.builder()
                        .fdaId(fdaId)
                        .custId(role.custId())
                        .roleTyp(role.roleType().name())
                        .isPrimary(Boolean.TRUE.equals(role.isPrimary()))
                        .efctvDt(efctvDt)
                        .build())
                .collect(Collectors.toList());
    }

    private String firstNonBlank(String requested, String fallback) {
        return StringUtils.hasText(requested) ? requested : fallback;
    }
}

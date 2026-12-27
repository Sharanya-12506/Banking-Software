package com.banklab.fdservice.service;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.banklab.fdservice.dto.GlAccountType;
import com.banklab.fdservice.entity.FdGlAccount;
import com.banklab.fdservice.repository.FdGlAccountRepository;
import com.banklab.fdservice.time.BusinessTime;

import lombok.RequiredArgsConstructor;

/**
 * Owns FD_GL_ACCOUNTS: the internal ledger codes fd-service posts to, and their
 * running FDGL_CURRENT_BAL. Codes are configuration (fd.gl.*); the rows are seeded on
 * first use so a fresh fd_db can post immediately.
 *
 * <p>One set of rows per currency the bank books FDs in. A GL balance is a sum of money, and
 * money in different currencies does not add up, so the configured code is suffixed with the
 * ISO 4217 code for every currency but the bank's base one (fd.gl.currency): FD_DEP_LIAB holds
 * the INR liability, FD_DEP_LIAB_JPY the yen one, FD_DEP_LIAB_KWD the dinar one. The base
 * currency keeps the bare code, so balances booked before this split stay where they are.
 *
 * <pre>
 * code (default)   type       used for
 * FD_DEP_LIAB      LIABILITY  money the bank owes FD customers (principal + capitalized interest)
 * FD_INT_EXP       EXPENSE    interest the bank pays on FDs, recognised daily as it accrues
 * FD_INT_PAYABLE   LIABILITY  interest accrued but not yet credited or paid out
 * FD_SETTLEMENT    ASSET      customer settlement / savings clearing — where deposits come from and payouts go
 * FD_PENALTY_INC   INCOME     premature-withdrawal penalties
 * </pre>
 */
@Service
@RequiredArgsConstructor
public class GlAccountService {

    private final FdGlAccountRepository repository;

    @Value("${fd.gl.deposit-liability}")
    private String depositLiabilityCd;

    @Value("${fd.gl.interest-expense}")
    private String interestExpenseCd;

    @Value("${fd.gl.interest-payable}")
    private String interestPayableCd;

    @Value("${fd.gl.settlement}")
    private String settlementCd;

    @Value("${fd.gl.penalty-income}")
    private String penaltyIncomeCd;

    @Value("${fd.gl.currency}")
    private String glCurrency;

    public String depositLiabilityCd() {
        return depositLiabilityCd;
    }

    public String interestExpenseCd() {
        return interestExpenseCd;
    }

    public String interestPayableCd() {
        return interestPayableCd;
    }

    public String settlementCd() {
        return settlementCd;
    }

    public String depositLiabilityCd(String currency) {
        return codeFor(depositLiabilityCd, currency);
    }

    public String interestExpenseCd(String currency) {
        return codeFor(interestExpenseCd, currency);
    }

    public String interestPayableCd(String currency) {
        return codeFor(interestPayableCd, currency);
    }

    public String settlementCd(String currency) {
        return codeFor(settlementCd, currency);
    }

    public String penaltyIncomeCd(String currency) {
        return codeFor(penaltyIncomeCd, currency);
    }

    @Transactional(readOnly = true)
    public boolean exists(String code) {
        return repository.existsById(code);
    }

    public String penaltyIncomeCd() {
        return penaltyIncomeCd;
    }

    /** Seeds the base currency's set (fd.gl.currency). */
    @Transactional
    public void ensureDefaults() {
        ensureDefaults(glCurrency);
    }

    /** Seeds this currency's set of GL accounts, if it has none yet. */
    @Transactional
    public void ensureDefaults(String currency) {
        String ccy = normalise(currency);
        defaults(ccy).forEach((code, definition) -> {
            if (!repository.existsById(code)) {
                FdGlAccount account = FdGlAccount.builder()
                        .fdglCd(code)
                        .name(definition.name())
                        .typ(definition.type().name())
                        .ccyCd(ccy)
                        .currentBal(BigDecimal.ZERO.setScale(CurrencyDecimals.forCurrency(ccy)))
                        .isActive(true)
                        .efctvDt(BusinessTime.today())
                        .build();
                account.stampAudit(FdLedgerService.SYSTEM_USER, "C");
                repository.save(account);
            }
        });
    }

    /**
     * Applies one balanced two-leg posting to the running balances. Both rows are
     * locked in code order, so two concurrent postings touching the same pair of GL
     * accounts can't deadlock.
     */
    @Transactional
    public void applyPosting(String debitCd, String creditCd, BigDecimal amount, String currency) {
        String first = debitCd.compareTo(creditCd) <= 0 ? debitCd : creditCd;
        String second = first.equals(debitCd) ? creditCd : debitCd;
        FdGlAccount firstAccount = lockActive(first, currency);
        FdGlAccount secondAccount = lockActive(second, currency);
        FdGlAccount debit = first.equals(debitCd) ? firstAccount : secondAccount;
        FdGlAccount credit = first.equals(debitCd) ? secondAccount : firstAccount;

        debit.setCurrentBal(debit.getCurrentBal().add(signedEffect(debit.getTyp(), true, amount)));
        credit.setCurrentBal(credit.getCurrentBal().add(signedEffect(credit.getTyp(), false, amount)));
        debit.stampAudit(FdLedgerService.SYSTEM_USER, "U");
        credit.stampAudit(FdLedgerService.SYSTEM_USER, "U");
    }

    @Transactional(readOnly = true)
    public List<FdGlAccount> findAll() {
        return repository.findAllByOrderByFdglCdAsc();
    }

    /**
     * Balance effect of one leg: debits raise debit-normal accounts (ASSET, EXPENSE)
     * and lower credit-normal ones (LIABILITY, INCOME); credits do the opposite.
     */
    static BigDecimal signedEffect(String glType, boolean isDebit, BigDecimal amount) {
        boolean debitNormal = GlAccountType.valueOf(glType).isDebitNormal();
        return debitNormal == isDebit ? amount : amount.negate();
    }

    /** The configured code for the base currency, that code suffixed with the ISO code for any other. */
    private String codeFor(String baseCode, String currency) {
        String ccy = normalise(currency);
        return ccy.equals(normalise(glCurrency)) ? baseCode : baseCode + "_" + ccy;
    }

    private String normalise(String currency) {
        return currency == null || currency.isBlank()
                ? glCurrency.trim().toUpperCase(Locale.ROOT)
                : currency.trim().toUpperCase(Locale.ROOT);
    }

    private FdGlAccount lockActive(String code, String currency) {
        FdGlAccount account = repository.lockByCode(code).orElseGet(() -> {
            ensureDefaults(currency);
            return repository.lockByCode(code).orElseThrow(() -> new GlAccountNotConfiguredException(
                    "No FD_GL_ACCOUNTS row configured for GL code '" + code + "'"));
        });
        if (!Boolean.TRUE.equals(account.getIsActive())) {
            throw new GlAccountNotConfiguredException("GL account '" + code + "' is not active");
        }
        return account;
    }

    private Map<String, GlDefinition> defaults(String currency) {
        String tag = currency.equals(normalise(glCurrency)) ? "" : " (" + currency + ")";
        Map<String, GlDefinition> defaults = new LinkedHashMap<>();
        defaults.put(codeFor(depositLiabilityCd, currency),
                new GlDefinition("Fixed Deposits - Customer Liability" + tag, GlAccountType.LIABILITY));
        defaults.put(codeFor(interestExpenseCd, currency),
                new GlDefinition("Interest Expense on Fixed Deposits" + tag, GlAccountType.EXPENSE));
        defaults.put(codeFor(interestPayableCd, currency),
                new GlDefinition("Interest Payable on Fixed Deposits" + tag, GlAccountType.LIABILITY));
        defaults.put(codeFor(settlementCd, currency),
                new GlDefinition("Customer Settlement Clearing" + tag, GlAccountType.ASSET));
        defaults.put(codeFor(penaltyIncomeCd, currency),
                new GlDefinition("Premature Withdrawal Penalty Income" + tag, GlAccountType.INCOME));
        return defaults;
    }

    private record GlDefinition(String name, GlAccountType type) {
    }
}

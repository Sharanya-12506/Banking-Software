package com.banklab.fdservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import com.banklab.fdservice.client.SavingsUpstreamClient;
import com.banklab.fdservice.client.SavingsUpstreamClient.CurrentUser;
import com.banklab.fdservice.client.SavingsUpstreamClient.CustomerProfile;
import com.banklab.fdservice.client.SavingsUpstreamClient.SavingsRate;
import com.banklab.fdservice.entity.FdAccount;
import com.banklab.fdservice.entity.SavingsAccount;
import com.banklab.fdservice.entity.SavingsTransaction;
import com.banklab.fdservice.repository.FdAccountRepository;
import com.banklab.fdservice.repository.SavingsAccountRepository;
import com.banklab.fdservice.repository.SavingsTransactionRepository;
import com.banklab.fdservice.service.SavingsAccountService.Caller;

/** Savings rules: staff approval, the account limit, stacked extras, ISO 4217 decimals, FD funding checks and closing. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SavingsAccountServiceTest {

    private static final LocalDate TODAY = LocalDate.parse("2026-10-18");
    private static final Caller CUSTOMER = new Caller("lakshmi", "CUSTOMER", "token");
    private static final Caller OFFICER = new Caller("officer", "BANK_OFFICER", "staff-token");

    @Mock private SavingsAccountRepository accounts;
    @Mock private SavingsTransactionRepository transactions;
    @Mock private SavingsUpstreamClient upstream;
    @Mock private BusinessClockService clock;
    @Mock private FdAccountRepository fdAccounts;

    private SavingsAccountService service;

    @BeforeEach
    void setUp() {
        service = new SavingsAccountService(accounts, transactions, upstream, clock, fdAccounts);
        ReflectionTestUtils.setField(service, "maxAccountsPerCustomer", 5);
        ReflectionTestUtils.setField(service, "seniorCitizenAge", 60);
        ReflectionTestUtils.setField(service, "superSeniorCitizenAge", 80);
        ReflectionTestUtils.setField(service, "productCodePrefix", "SAV-");
        ReflectionTestUtils.setField(service, "branchCd", "001");
        ReflectionTestUtils.setField(service, "closureCharges", "");
        ReflectionTestUtils.setField(service, "closureChargeMonths", 12);
        when(upstream.currentUser("token")).thenReturn(new CurrentUser("lakshmi", "CUSTOMER", "CUST1"));
        when(fdAccounts.findByPayoutSavingsAcctAndSts(anyString(), eq("ACTIVE"))).thenReturn(List.of());
        when(clock.currentBusinessDate()).thenReturn(TODAY);
        when(accounts.saveAndFlush(any(SavingsAccount.class))).thenAnswer(i -> {
            SavingsAccount a = i.getArgument(0);
            a.setSbaId(42L);
            return a;
        });
    }

    @Test
    void aSeniorWomanGetsBothExtrasStackedAndTheAccountIsHeldInHerCountrysCurrency() {
        when(upstream.ownProfile("token")).thenReturn(profile("FEMALE", "1960-05-10", "REGULAR", "ACTIVE", "KWD"));
        when(upstream.savingsRate(eq("SAV-KWD"), eq(List.of("WOMEN", "SENIOR_CITIZEN")), eq("token"))).thenReturn(
                new SavingsRate("SAV-KWD", "KWD", new BigDecimal("2.50"),
                        Map.of("WOMEN", new BigDecimal("0.25"), "SENIOR_CITIZEN", new BigDecimal("0.50")),
                        new BigDecimal("3.25")));

        var view = service.open(CUSTOMER);

        assertThat(view.acctNum()).isEqualTo("SB0010000042");
        assertThat(view.currencyCode()).isEqualTo("KWD");
        assertThat(view.currencyDecimals()).isEqualTo(3);
        assertThat(view.interestRate()).isEqualByComparingTo("3.25");
        assertThat(view.status()).isEqualTo("PENDING_APPROVAL");
    }

    @Test
    void everyNewAccountWaitsForApprovalEvenForAVerifiedCustomer() {
        when(upstream.ownProfile("token")).thenReturn(profile("MALE", "1990-01-01", "REGULAR", "ACTIVE", "INR"));
        when(accounts.countByCustIdAndStsNotIn(eq("CUST1"), anyList())).thenReturn(2L);
        when(upstream.savingsRate(eq("SAV-INR"), eq(List.of()), eq("token"))).thenReturn(
                new SavingsRate("SAV-INR", "INR", new BigDecimal("2.50"), Map.of(), new BigDecimal("2.50")));

        assertThat(service.open(CUSTOMER).status()).isEqualTo("PENDING_APPROVAL");
    }

    @Test
    void anOfficerApprovesAPendingAccountOnceKycIsVerified() {
        SavingsAccount pending = account("INR", 2, "0");
        pending.setSts("PENDING_APPROVAL");
        when(accounts.lockByAcctNum("SB1")).thenReturn(Optional.of(pending));
        when(upstream.customer("CUST1", "staff-token")).thenReturn(profile("MALE", "1990-01-01", "REGULAR", "PENDING", "INR"));

        assertThatThrownBy(() -> service.approve(OFFICER, "SB1"))
                .isInstanceOfSatisfying(SavingsAccountException.class, e -> assertThat(e.getCode()).isEqualTo("KYC_NOT_VERIFIED"));
        assertThat(pending.getSts()).isEqualTo("PENDING_APPROVAL");

        when(upstream.customer("CUST1", "staff-token")).thenReturn(profile("MALE", "1990-01-01", "REGULAR", "ACTIVE", "INR"));
        var view = service.approve(OFFICER, "SB1");

        assertThat(view.status()).isEqualTo("ACTIVE");
        assertThat(view.decidedBy()).isEqualTo("officer");
        assertThat(view.decidedDate()).isEqualTo(TODAY);
        assertThatThrownBy(() -> service.approve(OFFICER, "SB1")) // already decided
                .isInstanceOfSatisfying(SavingsAccountException.class, e -> assertThat(e.getCode()).isEqualTo("NOT_PENDING_APPROVAL"));
    }

    @Test
    void customersCannotApproveAndRejectionsNeedAReason() {
        SavingsAccount pending = account("INR", 2, "0");
        pending.setSts("PENDING_APPROVAL");
        when(accounts.lockByAcctNum("SB1")).thenReturn(Optional.of(pending));

        assertThatThrownBy(() -> service.approve(CUSTOMER, "SB1"))
                .isInstanceOfSatisfying(SavingsAccountException.class, e -> assertThat(e.getCode()).isEqualTo("STAFF_ONLY"));
        assertThatThrownBy(() -> service.reject(OFFICER, "SB1", " "))
                .isInstanceOfSatisfying(SavingsAccountException.class, e -> assertThat(e.getCode()).isEqualTo("REASON_REQUIRED"));

        var view = service.reject(OFFICER, "SB1", "Address proof does not match");
        assertThat(view.status()).isEqualTo("REJECTED");
        assertThat(view.rejectReason()).isEqualTo("Address proof does not match");
    }

    @Test
    void pendingAccountsCannotTakeDepositsOrFundFds() {
        SavingsAccount pending = account("INR", 2, "5000");
        pending.setSts("PENDING_APPROVAL");
        when(accounts.lockByAcctNum("SB1")).thenReturn(Optional.of(pending));
        when(accounts.findByAcctNum("SB1")).thenReturn(Optional.of(pending));

        assertThatThrownBy(() -> service.deposit(OFFICER, "SB1", BigDecimal.TEN, null))
                .isInstanceOfSatisfying(SavingsAccountException.class, e -> assertThat(e.getCode()).isEqualTo("ACCOUNT_NOT_ACTIVE"));
        assertThatThrownBy(() -> service.resolvePayoutAccount("SB1", "CUST1", "INR"))
                .isInstanceOfSatisfying(SavingsAccountException.class, e -> assertThat(e.getCode()).isEqualTo("ACCOUNT_NOT_ACTIVE"));
    }

    @Test
    void theSixthAccountIsRefused() {
        when(upstream.ownProfile("token")).thenReturn(profile("MALE", "1990-01-01", "REGULAR", "ACTIVE", "INR"));
        when(accounts.countByCustIdAndStsNotIn("CUST1", List.of("CLOSED", "REJECTED"))).thenReturn(5L);

        assertThatThrownBy(() -> service.open(CUSTOMER))
                .isInstanceOfSatisfying(SavingsAccountException.class,
                        e -> assertThat(e.getCode()).isEqualTo("MAX_ACCOUNTS_REACHED"));
        verify(upstream, never()).savingsRate(any(), anyList(), any());
    }

    @Test
    void employeesAndMilitaryComeFromTheBanksCategory() {
        assertThat(service.eligibleCategories(profile("MALE", "1990-01-01", "MILITARY", "ACTIVE", "INR"), TODAY))
                .containsExactly("MILITARY");
        assertThat(service.eligibleCategories(profile("FEMALE", "1966-10-18", "EMPLOYEE", "ACTIVE", "INR"), TODAY))
                .containsExactly("WOMEN", "SENIOR_CITIZEN", "EMPLOYEE");
        assertThat(service.eligibleCategories(profile("MALE", "1966-10-19", "REGULAR", "ACTIVE", "INR"), TODAY))
                .isEmpty(); // turns 60 tomorrow
    }

    @Test
    void aStaffTagCanNeverGrantTheFactBasedCategories() {
        // a 35-year-old man tagged SENIOR_CITIZEN or WOMEN gets neither: age and gender decide
        assertThat(service.eligibleCategories(profile("MALE", "1991-01-01", "SENIOR_CITIZEN", "ACTIVE", "INR"), TODAY)).isEmpty();
        assertThat(service.eligibleCategories(profile("MALE", "1991-01-01", "WOMEN", "ACTIVE", "INR"), TODAY)).isEmpty();
        assertThat(service.eligibleCategories(profile("MALE", "1991-01-01", "SUPER_SENIOR", "ACTIVE", "INR"), TODAY)).isEmpty();
    }

    @Test
    void anEightyPlusWomanGetsWomenSeniorAndSuperSeniorAndStaffCategoriesStillCount() {
        assertThat(service.eligibleCategories(profile("FEMALE", "1944-01-01", "REGULAR", "ACTIVE", "INR"), TODAY))
                .containsExactly("WOMEN", "SENIOR_CITIZEN", "SUPER_SENIOR");
        assertThat(service.eligibleCategories(profile("MALE", "1990-01-01", "PREMIUM_USER", "ACTIVE", "INR"), TODAY))
                .containsExactly("PREMIUM_USER");
    }

    @Test
    void aCustomerIsAlwaysPricedOnTheirOwnProfile() {
        when(upstream.ownProfile("token")).thenReturn(profile("FEMALE", "1960-05-10", "REGULAR", "ACTIVE", "INR"));

        // the custId a customer passes is ignored: their own profile is read, never someone else's
        assertThat(service.eligibleCategoriesFor(CUSTOMER, "CUST-SOMEONE-ELSE", TODAY))
                .containsExactly("WOMEN", "SENIOR_CITIZEN");
        verify(upstream, never()).customer(any(), any());

        when(upstream.customer("CUST9", "staff-token")).thenReturn(profile("MALE", "1990-01-01", "MILITARY", "ACTIVE", "INR"));
        assertThat(service.eligibleCategoriesFor(OFFICER, "CUST9", TODAY)).containsExactly("MILITARY");
    }

    @Test
    void depositsCannotBeFinerThanTheCurrencysMinorUnit() {
        SavingsAccount kwd = account("KWD", 3, "0");
        when(accounts.lockByAcctNum("SB1")).thenReturn(Optional.of(kwd));
        when(upstream.customer("CUST1", "staff-token")).thenReturn(profile("MALE", "1990-01-01", "REGULAR", "ACTIVE", "KWD"));

        assertThat(service.deposit(OFFICER, "SB1", new BigDecimal("1234567.895"), null).balance())
                .isEqualByComparingTo("1234567.895");
        assertThatThrownBy(() -> service.deposit(OFFICER, "SB1", new BigDecimal("1.0005"), null))
                .isInstanceOf(SavingsAccountException.class);

        SavingsAccount jpy = account("JPY", 0, "0");
        when(accounts.lockByAcctNum("SB2")).thenReturn(Optional.of(jpy));
        assertThatThrownBy(() -> service.deposit(OFFICER, "SB2", new BigDecimal("100.5"), null))
                .isInstanceOf(SavingsAccountException.class);
    }

    @Test
    void customersCannotTakeDeposits() {
        assertThatThrownBy(() -> service.deposit(CUSTOMER, "SB1", BigDecimal.TEN, null))
                .isInstanceOfSatisfying(SavingsAccountException.class, e -> assertThat(e.getCode()).isEqualTo("STAFF_ONLY"));
    }

    @Test
    void fundingAnFdNeedsEnoughBalanceTheSameCurrencyAndTheCustomersOwnAccount() {
        when(accounts.lockByAcctNum("SB1")).thenReturn(Optional.of(account("INR", 2, "5000.00")));
        when(upstream.currentUser("token")).thenReturn(new CurrentUser("lakshmi", "CUSTOMER", "CUST1"));

        assertThatThrownBy(() -> service.debitForFd(CUSTOMER, "SB1", "CUST1", new BigDecimal("10000"), "INR", "FD1"))
                .isInstanceOfSatisfying(SavingsAccountException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INSUFFICIENT_BALANCE"));
        assertThatThrownBy(() -> service.debitForFd(CUSTOMER, "SB1", "CUST1", new BigDecimal("100"), "USD", "FD1"))
                .isInstanceOfSatisfying(SavingsAccountException.class,
                        e -> assertThat(e.getCode()).isEqualTo("CURRENCY_MISMATCH"));
        assertThatThrownBy(() -> service.debitForFd(CUSTOMER, "SB1", "CUST2", new BigDecimal("100"), "INR", "FD1"))
                .isInstanceOfSatisfying(SavingsAccountException.class,
                        e -> assertThat(e.getCode()).isEqualTo("NOT_YOUR_ACCOUNT"));
        assertThatThrownBy(() -> service.debitForFd(null, "SB1", "CUST1", new BigDecimal("100"), "INR", "FD1"))
                .isInstanceOfSatisfying(SavingsAccountException.class,
                        e -> assertThat(e.getCode()).isEqualTo("LOGIN_REQUIRED"));

        service.debitForFd(CUSTOMER, "SB1", "CUST1", new BigDecimal("4000.00"), "INR", "FD1");
        verify(transactions).save(any(SavingsTransaction.class));
    }

    @Test
    void quarterEndsAreTheLastDaysOfMarchJuneSeptemberAndDecember() {
        assertThat(SavingsInterestService.isQuarterEnd(LocalDate.parse("2026-03-31"))).isTrue();
        assertThat(SavingsInterestService.isQuarterEnd(LocalDate.parse("2026-12-31"))).isTrue();
        assertThat(SavingsInterestService.isQuarterEnd(LocalDate.parse("2026-09-29"))).isFalse();
        assertThat(SavingsInterestService.isQuarterEnd(LocalDate.parse("2026-10-31"))).isFalse();
    }

    @Test
    void quarterlyCreditRoundsToTheCurrencyAndKeepsTheRemainder() {
        SavingsAccount kwd = account("KWD", 3, "1000");
        kwd.setAccruedIntAmt(new BigDecimal("6.2504"));

        service.creditInterest(kwd, LocalDate.parse("2026-12-31"));

        assertThat(kwd.getBalance()).isEqualByComparingTo("1006.250");
        assertThat(kwd.getAccruedIntAmt()).isEqualByComparingTo("0.0004");
    }

    // ------------------------------------------------------------------ closing

    @Test
    void aCustomerAsksToCloseAndTheAccountWaitsForStaff() {
        SavingsAccount active = account("INR", 2, "1000");
        when(accounts.lockByAcctNum("SB1")).thenReturn(Optional.of(active));

        var view = service.requestClosure(CUSTOMER, "SB1", "Moving to another city");

        assertThat(view.status()).isEqualTo("CLOSURE_REQUESTED");
        assertThat(view.closeRequestedDate()).isEqualTo(TODAY);
        assertThat(view.closeRequestReason()).isEqualTo("Moving to another city");
        assertThat(view.balance()).isEqualByComparingTo("1000"); // nothing moves until staff close it
        assertThat(SavingsAccountService.EARNING).contains("CLOSURE_REQUESTED"); // still earns interest meanwhile
    }

    @Test
    void anAccountStillWaitingForApprovalIsCancelledStraightAway() {
        SavingsAccount pending = account("INR", 2, "0");
        pending.setSts("PENDING_APPROVAL");
        when(accounts.lockByAcctNum("SB1")).thenReturn(Optional.of(pending));

        var view = service.requestClosure(CUSTOMER, "SB1", null);

        assertThat(view.status()).isEqualTo("CLOSED");
        assertThat(view.closedBy()).isEqualTo("lakshmi");
    }

    @Test
    void onlyTheHolderCanAskAndStaffCannotAskForThem() {
        SavingsAccount active = account("INR", 2, "0");
        when(accounts.lockByAcctNum("SB1")).thenReturn(Optional.of(active));
        when(upstream.currentUser("token")).thenReturn(new CurrentUser("someone", "CUSTOMER", "CUST9"));

        assertThatThrownBy(() -> service.requestClosure(CUSTOMER, "SB1", null))
                .isInstanceOfSatisfying(SavingsAccountException.class, e -> assertThat(e.getCode()).isEqualTo("NOT_FOUND"));
        assertThatThrownBy(() -> service.requestClosure(OFFICER, "SB1", null))
                .isInstanceOfSatisfying(SavingsAccountException.class, e -> assertThat(e.getCode()).isEqualTo("CUSTOMERS_ONLY"));
        assertThat(active.getSts()).isEqualTo("ACTIVE");
    }

    @Test
    void anAccountPayingAnActiveFdCannotClose() {
        SavingsAccount active = account("INR", 2, "1000");
        when(accounts.lockByAcctNum("SB1")).thenReturn(Optional.of(active));
        FdAccount fd = new FdAccount();
        fd.setAcctNum("FD001000005");
        when(fdAccounts.findByPayoutSavingsAcctAndSts("SB1", "ACTIVE")).thenReturn(List.of(fd));

        assertThatThrownBy(() -> service.requestClosure(CUSTOMER, "SB1", null))
                .isInstanceOfSatisfying(SavingsAccountException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("ACCOUNT_LINKED_TO_FD");
                    assertThat(e.getMessage()).contains("FD001000005");
                });
        assertThat(active.getSts()).isEqualTo("ACTIVE");
    }

    @Test
    void closingCreditsInterestToYesterdayThenPaysTheRestInCash() {
        SavingsAccount account = account("INR", 2, "36500.00");
        account.setSts("CLOSURE_REQUESTED");
        account.setOpenDt(TODAY.minusYears(2));
        account.setIntRt(new BigDecimal("4.00"));
        account.setAccruedIntAmt(new BigDecimal("12.345"));
        account.setLastAccrualDt(TODAY.minusDays(11)); // 10 more days to accrue: 36500 x 4% x 10 / 365 = 40
        when(accounts.lockByAcctNum("SB1")).thenReturn(Optional.of(account));

        var view = service.close(OFFICER, "SB1", "CASH", null);

        assertThat(view.status()).isEqualTo("CLOSED");
        assertThat(view.balance()).isEqualByComparingTo("0");
        assertThat(view.closedBy()).isEqualTo("officer");
        assertThat(view.closedDate()).isEqualTo(TODAY);
        assertThat(account.getAccruedIntAmt()).isEqualByComparingTo("0");
        var posted = org.mockito.ArgumentCaptor.forClass(SavingsTransaction.class);
        verify(transactions, org.mockito.Mockito.times(2)).save(posted.capture());
        assertThat(posted.getAllValues()).extracting(SavingsTransaction::getTxnTyp).containsExactly("INTEREST", "CLOSURE_CASH");
        assertThat(posted.getAllValues().get(0).getAmt()).isEqualByComparingTo("52.35"); // 12.345 + 40, rounded to paise
        assertThat(posted.getAllValues().get(1).getAmt()).isEqualByComparingTo("36552.35");
    }

    @Test
    void theBalanceCanMoveToAnotherOfTheCustomersAccountsInTheSameCurrency() {
        SavingsAccount account = account("KWD", 3, "250.125");
        account.setSts("CLOSURE_REQUESTED");
        SavingsAccount other = account("KWD", 3, "10");
        other.setSbaId(2L);
        other.setAcctNum("SB2");
        when(accounts.lockByAcctNum("SB1")).thenReturn(Optional.of(account));
        when(accounts.lockByAcctNum("SB2")).thenReturn(Optional.of(other));

        service.close(OFFICER, "SB1", "TRANSFER", "SB2");

        assertThat(account.getSts()).isEqualTo("CLOSED");
        assertThat(account.getBalance()).isEqualByComparingTo("0");
        assertThat(other.getBalance()).isEqualByComparingTo("260.125");
    }

    @Test
    void aTransferMustGoToTheSameCustomersActiveAccountInTheSameCurrency() {
        SavingsAccount account = account("INR", 2, "100");
        account.setSts("CLOSURE_REQUESTED");
        SavingsAccount usd = account("USD", 2, "0");
        usd.setAcctNum("SB2");
        SavingsAccount theirs = account("INR", 2, "0");
        theirs.setAcctNum("SB3");
        theirs.setCustId("CUST9");
        when(accounts.lockByAcctNum("SB1")).thenReturn(Optional.of(account));
        when(accounts.lockByAcctNum("SB2")).thenReturn(Optional.of(usd));
        when(accounts.lockByAcctNum("SB3")).thenReturn(Optional.of(theirs));

        assertThatThrownBy(() -> service.close(OFFICER, "SB1", "TRANSFER", "SB2"))
                .isInstanceOfSatisfying(SavingsAccountException.class, e -> assertThat(e.getCode()).isEqualTo("CURRENCY_MISMATCH"));
        assertThatThrownBy(() -> service.close(OFFICER, "SB1", "TRANSFER", "SB3"))
                .isInstanceOfSatisfying(SavingsAccountException.class, e -> assertThat(e.getCode()).isEqualTo("NOT_CUSTOMERS_ACCOUNT"));
        assertThatThrownBy(() -> service.close(OFFICER, "SB1", "TRANSFER", "SB1"))
                .isInstanceOfSatisfying(SavingsAccountException.class, e -> assertThat(e.getCode()).isEqualTo("SAME_ACCOUNT"));
        assertThatThrownBy(() -> service.close(OFFICER, "SB1", null, null))
                .isInstanceOfSatisfying(SavingsAccountException.class, e -> assertThat(e.getCode()).isEqualTo("PAYOUT_REQUIRED"));
        assertThat(account.getSts()).isEqualTo("CLOSURE_REQUESTED");
    }

    @Test
    void anEmptyAccountClosesWithoutAPayout() {
        SavingsAccount account = account("INR", 2, "0");
        account.setSts("CLOSURE_REQUESTED");
        when(accounts.lockByAcctNum("SB1")).thenReturn(Optional.of(account));

        assertThat(service.close(OFFICER, "SB1", null, null).status()).isEqualTo("CLOSED");
        verify(transactions, never()).save(any(SavingsTransaction.class));
    }

    @Test
    void staffCloseOnlyRequestedAccountsAndCustomersCannotClose() {
        SavingsAccount active = account("INR", 2, "0");
        when(accounts.lockByAcctNum("SB1")).thenReturn(Optional.of(active));

        assertThatThrownBy(() -> service.close(OFFICER, "SB1", "CASH", null))
                .isInstanceOfSatisfying(SavingsAccountException.class, e -> assertThat(e.getCode()).isEqualTo("CLOSURE_NOT_REQUESTED"));
        active.setSts("CLOSURE_REQUESTED");
        assertThatThrownBy(() -> service.close(CUSTOMER, "SB1", "CASH", null))
                .isInstanceOfSatisfying(SavingsAccountException.class, e -> assertThat(e.getCode()).isEqualTo("STAFF_ONLY"));
    }

    @Test
    void aDeclinedRequestPutsTheAccountBackToActiveWithTheReason() {
        SavingsAccount account = account("INR", 2, "100");
        account.setSts("CLOSURE_REQUESTED");
        when(accounts.lockByAcctNum("SB1")).thenReturn(Optional.of(account));

        assertThatThrownBy(() -> service.declineClosure(OFFICER, "SB1", " "))
                .isInstanceOfSatisfying(SavingsAccountException.class, e -> assertThat(e.getCode()).isEqualTo("REASON_REQUIRED"));
        var view = service.declineClosure(OFFICER, "SB1", "A cheque is still being cleared");

        assertThat(view.status()).isEqualTo("ACTIVE");
        assertThat(view.closeDeclineReason()).isEqualTo("A cheque is still being cleared");
    }

    @Test
    void theClosingChargeAppliesOnlyWithinThePeriodInTheAccountsCurrency() {
        ReflectionTestUtils.setField(service, "closureCharges", "INR:500, kwd:2.5");
        SavingsAccount inr = account("INR", 2, "300");
        inr.setOpenDt(TODAY.minusMonths(3));

        assertThat(service.closureCharge(inr, TODAY)).isEqualByComparingTo("500");
        inr.setOpenDt(TODAY.minusMonths(12));
        assertThat(service.closureCharge(inr, TODAY)).isEqualByComparingTo("0");
        SavingsAccount jpy = account("JPY", 0, "300");
        assertThat(service.closureCharge(jpy, TODAY)).isEqualByComparingTo("0"); // no charge set for JPY

        // the charge never takes the balance below zero
        inr.setOpenDt(TODAY.minusMonths(3));
        inr.setSts("CLOSURE_REQUESTED");
        when(accounts.lockByAcctNum("SB1")).thenReturn(Optional.of(inr));
        service.close(OFFICER, "SB1", "CASH", null);
        assertThat(inr.getBalance()).isEqualByComparingTo("0");
    }

    private static CustomerProfile profile(String gender, String dob, String category, String status, String ccy) {
        return new CustomerProfile("CUST1", "Lakshmi Rao", gender, LocalDate.parse(dob), status, category, "Kuwait", ccy);
    }

    private static SavingsAccount account(String ccy, int decimals, String balance) {
        return SavingsAccount.builder().sbaId(1L).acctNum("SB1").custId("CUST1").ccyCd(ccy).ccyDecimals(decimals)
                .balance(new BigDecimal(balance).setScale(3)).accruedIntAmt(BigDecimal.ZERO)
                .baseRt(new BigDecimal("2.50")).intRt(new BigDecimal("2.50")).sts("ACTIVE").openDt(TODAY).build();
    }
}

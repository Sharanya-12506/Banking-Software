package com.banklab.fdservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.banklab.fdservice.client.ProductDetails;
import com.banklab.fdservice.client.ProductPricingClient;
import com.banklab.fdservice.client.StackedRate;
import com.banklab.fdservice.dto.AccountStatus;
import com.banklab.fdservice.dto.InterestType;
import com.banklab.fdservice.dto.RenewFdAccountRequest;
import com.banklab.fdservice.entity.FdAccount;
import com.banklab.fdservice.entity.FdAccountRole;
import com.banklab.fdservice.repository.FdAccountRepository;
import com.banklab.fdservice.repository.FdAccountRoleRepository;

@ExtendWith(MockitoExtension.class)
class MaturityRenewalServiceTest {

    private static final LocalDate MATURITY = LocalDate.parse("2027-01-01");

    @Mock private FdAccountRepository accounts;
    @Mock private FdAccountRoleRepository roles;
    @Mock private AccountNumberGenerator numbers;
    @Mock private BusinessClockService clock;
    @Mock private InterestPostingService interestPosting;
    @Mock private FdLedgerService ledger;
    @Mock private ProductPricingClient products;
    @Mock private FdAccountService fdAccounts;
    @Mock private SavingsAccountService savingsAccounts;

    private MaturityRenewalService service;

    @BeforeEach
    void setUp() {
        service = new MaturityRenewalService(accounts, roles, numbers, clock, interestPosting,
                new InterestCalculator(), ledger, products, fdAccounts, savingsAccounts);
        ReflectionTestUtils.setField(service, "defaultBranchCd", "001");
        ReflectionTestUtils.setField(service, "defaultInterestType", InterestType.COMPOUND);
    }

    @Test
    void renewsAMaturedActiveAccountIntoANewLinkedAccountAndCopiesRoles() {
        FdAccount old = activeAccount();
        when(accounts.lockById(old.getFdaId())).thenReturn(Optional.of(old));
        when(clock.currentBusinessDate()).thenReturn(MATURITY);
        when(numbers.generate("001")).thenReturn("FD001000099");
        when(interestPosting.hasContractedRate(old)).thenReturn(true);
        when(accounts.saveAndFlush(any(FdAccount.class))).thenAnswer(call -> call.getArgument(0));
        when(roles.findByFdaId(old.getFdaId())).thenReturn(List.of(FdAccountRole.builder()
                .fdaId(old.getFdaId()).custId("CUST-001").roleTyp("OWNER").isPrimary(true).build()));
        when(products.getProduct("FD-REG")).thenReturn(product("ACTIVE"));
        // today's rates for the categories the customer has today (Employee extra gone, Women + Senior kept)
        when(fdAccounts.stackedRate(eq(STAFF), eq("CUST-001"), eq("FD-REG"), eq(new BigDecimal("100000.00")), eq(6),
                eq(MATURITY))).thenReturn(new StackedRate("FDREG-6-GEN", new BigDecimal("6.40"),
                        Map.of("WOMEN", new BigDecimal("0.10"), "SENIOR_CITIZEN", new BigDecimal("0.50")),
                        new BigDecimal("7.00"), new BigDecimal("8.50"), false, new BigDecimal("7.00")));

        var response = service.renew(old.getFdaId(), new RenewFdAccountRequest(6), STAFF);

        ArgumentCaptor<FdAccount> renewedCaptor = ArgumentCaptor.forClass(FdAccount.class);
        verify(accounts).saveAndFlush(renewedCaptor.capture());
        FdAccount renewed = renewedCaptor.getValue();
        assertThat(renewed.getRenewedFromId()).isEqualTo(old.getFdaId());
        assertThat(renewed.getAcctNum()).isEqualTo("FD001000099");
        assertThat(renewed.getPrincipalAmt()).isEqualByComparingTo("100000.00");
        assertThat(renewed.getMatDt()).isEqualTo(LocalDate.parse("2027-07-01"));
        assertThat(renewed.getIntRt()).isEqualByComparingTo("7.00");
        assertThat(renewed.getRateId()).isEqualTo("FDREG-6-GEN");
        assertThat(renewed.getCategoryCd().split(",")).containsExactlyInAnyOrder("WOMEN", "SENIOR_CITIZEN");
        assertThat(response.status()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(old.getSts()).isEqualTo(AccountStatus.MATURED_RENEWED.name());
        assertThat(old.getPrincipalBal()).isEqualByComparingTo("100000.00");

        verify(interestPosting).bringAccrualTo(eq(old), eq(MATURITY), eq(MATURITY), eq(FdLedgerService.API_USER));
        verify(interestPosting).settleAccruedInterest(eq(old), eq(MATURITY), eq(MATURITY), any(UUID.class),
                eq(FdLedgerService.API_USER));
        verify(ledger).postRenewalTransferOut(eq(old), eq(new BigDecimal("100000.00")), eq(MATURITY),
                any(UUID.class), eq(FdLedgerService.API_USER));
        verify(ledger).postRenewalTransferIn(eq(renewed), eq(new BigDecimal("100000.00")), eq(MATURITY),
                any(UUID.class), eq(FdLedgerService.API_USER));
        verify(roles).saveAll(any());
    }

    @Test
    void rejectsRenewalBeforeMaturity() {
        FdAccount old = activeAccount();
        when(accounts.lockById(old.getFdaId())).thenReturn(Optional.of(old));
        when(clock.currentBusinessDate()).thenReturn(MATURITY.minusDays(1));

        assertThatThrownBy(() -> service.renew(old.getFdaId(), null))
                .isInstanceOf(AccountNotRenewableException.class)
                .extracting("code").isEqualTo(AccountNotRenewableException.ACCOUNT_NOT_MATURED);
    }

    @Test
    void aWithdrawnProductCannotBeRenewedAndNothingIsSettledOrSaved() {
        FdAccount old = activeAccount();
        when(accounts.lockById(old.getFdaId())).thenReturn(Optional.of(old));
        when(clock.currentBusinessDate()).thenReturn(MATURITY);
        when(products.getProduct("FD-REG")).thenReturn(product("WITHDRAWN"));

        assertThatThrownBy(() -> service.renew(old.getFdaId(), null, STAFF))
                .isInstanceOfSatisfying(SavingsAccountException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("PRODUCT_NOT_ACTIVE");
                    assertThat(e.getMessage()).contains("WITHDRAWN").contains("close it");
                });
        verifyNoInteractions(interestPosting, ledger, fdAccounts);
        verify(accounts, never()).saveAndFlush(any());
        assertThat(old.getSts()).isEqualTo("ACTIVE");
    }

    private static final SavingsAccountService.Caller STAFF = new SavingsAccountService.Caller("officer", "BANK_OFFICER", "t");

    private static ProductDetails product(String status) {
        return new ProductDetails("FD-REG", "Regular FD", "INR", "QUARTERLY", "QUARTERLY", "PAYOUT", "COMPOUND",
                status, null, null);
    }

    private static FdAccount activeAccount() {
        return FdAccount.builder()
                .fdaId(UUID.randomUUID())
                .acctNum("FD0010000012")
                .custId("CUST-001")
                .prdCode("FD-REG")
                .rateId("RATE-12M")
                .ccyCd("INR")
                .ccyDecimals(2)
                .principalAmt(new BigDecimal("100000.00"))
                .principalBal(new BigDecimal("100000.00"))
                .accruedIntAmt(BigDecimal.ZERO)
                .intRt(new BigDecimal("6.50"))
                .intTyp("COMPOUND")
                .compoundFreq("QUARTERLY")
                .payoutFreq("ON_MATURITY")
                .dayCountConv("ACT/ACT")
                .tenureMonths(12)
                .openDt(LocalDate.parse("2026-01-01"))
                .valueDt(LocalDate.parse("2026-01-01"))
                .matDt(MATURITY)
                .matInstruction("PAYOUT")
                .sts("ACTIVE")
                .build();
    }
}

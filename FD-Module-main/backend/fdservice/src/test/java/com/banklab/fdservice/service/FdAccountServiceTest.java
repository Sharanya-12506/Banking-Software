package com.banklab.fdservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import com.banklab.fdservice.client.CustomerDto;
import com.banklab.fdservice.client.CustomerServiceClient;
import com.banklab.fdservice.client.ProductDetails;
import com.banklab.fdservice.client.ProductPricingClient;
import com.banklab.fdservice.client.ProductPricingClientException;
import com.banklab.fdservice.client.StackedRate;
import com.banklab.fdservice.dto.AssignRoleRequest;
import com.banklab.fdservice.dto.CreateFdAccountRequest;
import com.banklab.fdservice.dto.InterestType;
import com.banklab.fdservice.dto.MaturityInstruction;
import com.banklab.fdservice.dto.RoleType;
import com.banklab.fdservice.entity.FdAccount;
import com.banklab.fdservice.repository.FdAccountRepository;
import com.banklab.fdservice.repository.FdAccountRoleRepository;

/**
 * Unit tests for FD creation logic with collaborators mocked (the interest calculator
 * is real — it's pure).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class FdAccountServiceTest {

    private static final LocalDate BUSINESS_DATE = LocalDate.parse("2026-01-01");

    @Mock
    private ProductPricingClient productPricingClient;
    @Mock
    private CustomerServiceClient customerServiceClient;
    @Mock
    private AccountNumberGenerator accountNumberGenerator;
    @Mock
    private FdAccountRepository accountRepository;
    @Mock
    private FdAccountRoleRepository roleRepository;
    @Mock
    private BusinessClockService businessClockService;
    @Mock
    private FdLedgerService ledgerService;
    @Mock
    private SavingsAccountService savingsAccountService;

    private FdAccountService service;

    @BeforeEach
    void setUp() {
        service = new FdAccountService(productPricingClient, customerServiceClient, accountNumberGenerator,
                accountRepository, roleRepository, businessClockService, new InterestCalculator(), ledgerService,
                savingsAccountService, org.mockito.Mockito.mock(com.banklab.fdservice.client.NotificationClient.class));
        ReflectionTestUtils.setField(service, "defaultBranchCd", "001");
        ReflectionTestUtils.setField(service, "defaultInterestType", InterestType.COMPOUND);
        ReflectionTestUtils.setField(service, "defaultDayCountConvention", "ACT/ACT");

        when(customerServiceClient.getCustomer("CUST-001")).thenReturn(new CustomerDto("CUST-001", "Asha Rao", "ACTIVE"));
        when(productPricingClient.getProduct("FD-REG")).thenReturn(new ProductDetails(
                "FD-REG", "Regular Fixed Deposit", "INR", "QUARTERLY", "ON_MATURITY", "PAYOUT", null));
        // the rate comes from product-service's stacked quote for the customer's profile categories (none by default)
        when(productPricingClient.getStackedRate(anyString(), anyList(), any(), anyInt(), any()))
                .thenReturn(stacked("RATE-12M", "6.50", Map.of(), "6.50"));
        when(productPricingClient.getProduct("FD-JPY")).thenReturn(new ProductDetails(
                "FD-JPY", "Yen Fixed Deposit", "JPY", "QUARTERLY", "ON_MATURITY", "PAYOUT", null));
        when(productPricingClient.getProduct("FD-KWD")).thenReturn(new ProductDetails(
                "FD-KWD", "Dinar Fixed Deposit", "KWD", "QUARTERLY", "ON_MATURITY", "PAYOUT", null));
        when(accountNumberGenerator.generate("001")).thenReturn("FD0010000427");
        when(businessClockService.currentBusinessDate()).thenReturn(BUSINESS_DATE);
        when(accountRepository.saveAndFlush(any(FdAccount.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void bookingSnapshotsTermsOnTheBusinessDateQuotesMaturityAndPostsTheInitialDeposit() {
        var response = service.createAccount(request("RATE-12M", "INR", null, null, null, owner()));

        FdAccount saved = savedAccount();
        assertThat(saved.getIntTyp()).isEqualTo("COMPOUND");
        assertThat(saved.getIntRt()).isEqualByComparingTo("6.50");
        assertThat(saved.getCompoundFreq()).isEqualTo("QUARTERLY");
        assertThat(saved.getPayoutFreq()).isEqualTo("ON_MATURITY");
        assertThat(saved.getDayCountConv()).isEqualTo("ACT/ACT");
        assertThat(saved.getOpenDt()).isEqualTo(BUSINESS_DATE);
        assertThat(saved.getValueDt()).isEqualTo(BUSINESS_DATE);
        assertThat(saved.getMatDt()).isEqualTo(LocalDate.parse("2027-01-01"));
        assertThat(saved.getMatAmt()).isEqualByComparingTo("106660.15");
        assertThat(saved.getCcyDecimals()).isEqualTo(2);
        assertThat(saved.getPrincipalBal()).isEqualByComparingTo("100000.00");
        assertThat(saved.getSts()).isEqualTo("ACTIVE");
        assertThat(saved.getUserId()).isEqualTo(FdLedgerService.API_USER);
        assertThat(saved.getCrudValue()).isEqualTo("C");

        verify(roleRepository).saveAll(anyList());
        verify(ledgerService).postDeposit(same(saved), eq(BUSINESS_DATE), any(UUID.class), eq(FdLedgerService.API_USER));
        assertThat(response.acctNum()).isEqualTo("FD0010000427");
        assertThat(response.interestType()).isEqualTo(InterestType.COMPOUND);
        assertThat(response.matAmt()).isEqualByComparingTo("106660.15");
    }

    @Test
    void explicitSimpleInterestWithMonthlyPayoutIsKeptAndMaturesAtPrincipal() {
        service.createAccount(request("RATE-12M", "INR", InterestType.SIMPLE, null, "MONTHLY", owner()));

        FdAccount saved = savedAccount();
        assertThat(saved.getIntTyp()).isEqualTo("SIMPLE");
        assertThat(saved.getPayoutFreq()).isEqualTo("MONTHLY");
        assertThat(saved.getMatAmt()).isEqualByComparingTo("100000.00");
    }

    @Test
    void productDefaultInterestTypeIsUsedWhenTheRequestOmitsIt() {
        when(productPricingClient.getProduct("FD-SR")).thenReturn(new ProductDetails(
                "FD-SR", "Senior Citizen Fixed Deposit", "INR", "QUARTERLY", "MONTHLY", "PAYOUT", "SIMPLE"));

        service.createAccount(new CreateFdAccountRequest("CUST-001", "FD-SR", new BigDecimal("100000.00"), 12,
                "RATE-12M", null, "INR", null, null, null, MaturityInstruction.PAYOUT, owner(), null, null, null));

        FdAccount saved = savedAccount();
        assertThat(saved.getIntTyp()).isEqualTo("SIMPLE");
        assertThat(saved.getPayoutFreq()).isEqualTo("MONTHLY");
    }

    @Test
    void requestInterestTypeOverridesTheProductDefault() {
        when(productPricingClient.getProduct("FD-SR")).thenReturn(new ProductDetails(
                "FD-SR", "Senior Citizen Fixed Deposit", "INR", "QUARTERLY", "MONTHLY", "PAYOUT", "SIMPLE"));

        service.createAccount(new CreateFdAccountRequest("CUST-001", "FD-SR", new BigDecimal("100000.00"), 12,
                "RATE-12M", null, "INR", null, null, InterestType.COMPOUND, MaturityInstruction.PAYOUT, owner(), null, null, null));

        assertThat(savedAccount().getIntTyp()).isEqualTo("COMPOUND");
    }

    @Test
    void unknownProductInterestTypeIsRejected() {
        when(productPricingClient.getProduct("FD-X")).thenReturn(new ProductDetails(
                "FD-X", "Odd Product", "INR", "QUARTERLY", "ON_MATURITY", "PAYOUT", "FLOATING"));

        assertThatThrownBy(() -> service.createAccount(new CreateFdAccountRequest("CUST-001", "FD-X",
                new BigDecimal("100000.00"), 12, "RATE-12M", null, "INR", null, null, null,
                MaturityInstruction.PAYOUT, owner(), null, null, null)))
                .isInstanceOf(InvalidInterestTermsException.class);
        verify(accountRepository, never()).saveAndFlush(any());
    }

    @Test
    void principalWithMoreDecimalsThanTheCurrencyAllowsIsRejected() {
        assertThatThrownBy(() -> service.createAccount(new CreateFdAccountRequest("CUST-001", "FD-REG",
                new BigDecimal("1000.555"), 12, "RATE-12M", null, "INR", null, null, null,
                MaturityInstruction.PAYOUT, owner(), null, null, null)))
                .isInstanceOf(InvalidPrincipalException.class);
        assertThatThrownBy(() -> service.createAccount(new CreateFdAccountRequest("CUST-001", "FD-JPY",
                new BigDecimal("1000.5"), 12, "RATE-12M", null, "JPY", null, null, null,
                MaturityInstruction.PAYOUT, owner(), null, null, null)))
                .isInstanceOf(InvalidPrincipalException.class);

        verify(accountRepository, never()).saveAndFlush(any());
        verify(accountNumberGenerator, never()).generate(anyString());
    }

    @Test
    void principalWithTrailingZerosBeyondTheCurrencyDecimalsIsAccepted() {
        service.createAccount(new CreateFdAccountRequest("CUST-001", "FD-REG", new BigDecimal("1000.500"), 12,
                "RATE-12M", null, "INR", null, null, null, MaturityInstruction.PAYOUT, owner(), null, null, null));

        assertThat(savedAccount().getPrincipalAmt()).isEqualByComparingTo("1000.50");
    }

    @Test
    void noRateForTheProductTenureOrAmountIsRateNotAvailableBeforeAnAccountNumberIsMinted() {
        when(productPricingClient.getStackedRate(anyString(), anyList(), any(), anyInt(), any())).thenThrow(
                new ProductPricingClientException("no general rate fits", ProductPricingClientException.Reason.NOT_FOUND));

        assertThatThrownBy(() -> service.createAccount(request(null, "INR", null, null, null, owner())))
                .isInstanceOf(ProductTermsException.class)
                .extracting("code").isEqualTo("RATE_NOT_AVAILABLE");

        verify(accountNumberGenerator, never()).generate(anyString());
        verify(accountRepository, never()).saveAndFlush(any());
    }

    @Test
    void rateWithoutAnEffectiveRateIsRejectedAndNothingIsSaved() {
        when(productPricingClient.getStackedRate(anyString(), anyList(), any(), anyInt(), any()))
                .thenReturn(stacked("RATE-NIL", "6.50", Map.of(), null));

        assertThatThrownBy(() -> service.createAccount(request(null, "INR", null, null, null, owner())))
                .isInstanceOf(InvalidInterestTermsException.class)
                .hasMessageContaining("FDA_INT_RT");

        verify(accountRepository, never()).saveAndFlush(any());
        verifyNoInteractions(ledgerService);
    }

    @Test
    void zeroDecimalCurrencySnapshotsZeroDecimals() {
        service.createAccount(new CreateFdAccountRequest("CUST-001", "FD-JPY", new BigDecimal("100000"), 12,
                "RATE-12M", null, "JPY", null, null, null, MaturityInstruction.PAYOUT, owner(), null, null, null));

        FdAccount saved = savedAccount();
        assertThat(saved.getCcyDecimals()).isZero();
        assertThat(saved.getMatAmt().scale()).isZero();
    }

    /** KWD fils are thousandths: the third decimal has to survive both the check and FDA_PRINCIPAL_AMT. */
    @Test
    void threeDecimalCurrencyKeepsItsThirdDecimal() {
        service.createAccount(new CreateFdAccountRequest("CUST-001", "FD-KWD", new BigDecimal("1000.125"), 12,
                "RATE-12M", null, "KWD", null, null, null, MaturityInstruction.PAYOUT, owner(), null, null, null));

        FdAccount saved = savedAccount();
        assertThat(saved.getCcyDecimals()).isEqualTo(3);
        assertThat(saved.getPrincipalAmt()).isEqualByComparingTo("1000.125");
        assertThat(saved.getMatAmt().scale()).isEqualTo(3);
    }

    @Test
    void currencyDifferentFromTheProductIsRejectedBeforeAnAccountNumberIsMinted() {
        assertThatThrownBy(() -> service.createAccount(request("RATE-12M", "KWD", null, null, null, owner())))
                .isInstanceOf(CurrencyMismatchException.class)
                .hasMessageContaining("FD-REG")
                .hasMessageContaining("INR")
                .hasMessageContaining("KWD");

        verify(accountNumberGenerator, never()).generate(anyString());
        verify(accountRepository, never()).saveAndFlush(any());
        verifyNoInteractions(ledgerService, savingsAccountService);
    }

    @Test
    void omittedOrLowerCaseCurrencyIsBookedInTheProductCurrency() {
        service.createAccount(request("RATE-12M", null, null, null, null, owner()));
        service.createAccount(request("RATE-12M", "inr", null, null, null, owner()));

        ArgumentCaptor<FdAccount> captor = ArgumentCaptor.forClass(FdAccount.class);
        verify(accountRepository, times(2)).saveAndFlush(captor.capture());
        assertThat(captor.getAllValues()).extracting(FdAccount::getCcyCd).containsExactly("INR", "INR");
    }

    @Test
    void productThatIsNotActiveIsRejected() {
        when(productPricingClient.getProduct("FD-DRAFT")).thenReturn(new ProductDetails("FD-DRAFT", "Draft FD", "INR",
                "QUARTERLY", "ON_MATURITY", "PAYOUT", null, "DRAFT", null, null));

        assertThatThrownBy(() -> service.createAccount(bookingOf("FD-DRAFT", "RATE-12M", null, 12, "100000.00")))
                .isInstanceOf(ProductTermsException.class)
                .extracting("code").isEqualTo("PRODUCT_NOT_ACTIVE");
        verify(accountNumberGenerator, never()).generate(anyString());
    }

    @Test
    void principalOutsideTheProductLimitsIsRejected() {
        when(productPricingClient.getProduct("FD-LIM")).thenReturn(new ProductDetails("FD-LIM", "Limited FD", "INR",
                "QUARTERLY", "ON_MATURITY", "PAYOUT", null, "ACTIVE", new BigDecimal("1000"), new BigDecimal("50000")));

        assertThatThrownBy(() -> service.createAccount(bookingOf("FD-LIM", "RATE-12M", null, 12, "50000.01")))
                .isInstanceOf(ProductTermsException.class)
                .extracting("code").isEqualTo("PRINCIPAL_OUT_OF_RANGE");
        assertThatThrownBy(() -> service.createAccount(bookingOf("FD-LIM", "RATE-12M", null, 12, "999.99")))
                .isInstanceOf(ProductTermsException.class)
                .extracting("code").isEqualTo("PRINCIPAL_OUT_OF_RANGE");
    }

    @Test
    void theRequestCannotPickACategoryOrRateRowAndEveryEligibleExtraIsBookedStacked() {
        var officer = new SavingsAccountService.Caller("officer", "BANK_OFFICER", "token");
        when(savingsAccountService.eligibleCategoriesFor(officer, "CUST-001", BUSINESS_DATE))
                .thenReturn(List.of("WOMEN", "SENIOR_CITIZEN"));
        when(productPricingClient.getStackedRate("FD-REG", List.of("WOMEN", "SENIOR_CITIZEN"),
                new BigDecimal("100000.00"), 12, BUSINESS_DATE)).thenReturn(stacked("FDREG-12-GEN", "6.40",
                        Map.of("WOMEN", new BigDecimal("0.10"), "SENIOR_CITIZEN", new BigDecimal("0.50")), "7.00"));

        // the request names another row and category: both are ignored
        service.createAccount(bookingOf("FD-REG", "R-PICKED", "EMPLOYEE", 12, "100000.00"), officer);

        FdAccount saved = savedAccount();
        assertThat(saved.getRateId()).isEqualTo("FDREG-12-GEN");
        assertThat(saved.getCategoryCd().split(",")).containsExactlyInAnyOrder("WOMEN", "SENIOR_CITIZEN");
        assertThat(saved.getIntRt()).isEqualByComparingTo("7.00");
        verify(productPricingClient, never()).getRate(anyString());
        verify(productPricingClient, never()).getCategory(anyString());
    }

    @Test
    void withNoQualifyingCategoryTheAccountIsGeneral() {
        service.createAccount(bookingOf("FD-REG", null, null, 12, "100000.00"));
        assertThat(savedAccount().getCategoryCd()).isEqualTo("GENERAL");
    }

    @Test
    void productRenewPrincipalDefaultBooksAsRenew() {
        when(productPricingClient.getProduct("FD-RNW")).thenReturn(new ProductDetails("FD-RNW", "Renewing FD", "INR",
                "QUARTERLY", "MATURITY", "RENEW_PRINCIPAL", null));

        service.createAccount(new CreateFdAccountRequest("CUST-001", "FD-RNW", new BigDecimal("100000.00"), 12,
                "RATE-12M", null, "INR", null, null, null, null, owner(), null, null, null));

        FdAccount saved = savedAccount();
        assertThat(saved.getMatInstruction()).isEqualTo("RENEW");
        assertThat(saved.getPayoutFreq()).isEqualTo("ON_MATURITY");
    }

    private static StackedRate stacked(String baseRateId, String base, Map<String, BigDecimal> extras, String effective) {
        BigDecimal rate = effective == null ? null : new BigDecimal(effective);
        return new StackedRate(baseRateId, new BigDecimal(base), extras, rate, new BigDecimal("8.50"), false, rate);
    }

    private static CreateFdAccountRequest bookingOf(String productCode, String rateId, String categoryCd, int tenure,
            String principal) {
        return new CreateFdAccountRequest("CUST-001", productCode, new BigDecimal(principal), tenure, rateId,
                categoryCd, "INR", null, null, null, MaturityInstruction.PAYOUT, owner(), null, null, null);
    }

    @Test
    void unknownFrequencyIsRejectedBeforeAnythingIsSaved() {
        assertThatThrownBy(() -> service.createAccount(request("RATE-12M", "INR", null, "WEEKLY", null, owner())))
                .isInstanceOf(InvalidInterestTermsException.class);

        verify(accountRepository, never()).saveAndFlush(any());
        verifyNoInteractions(ledgerService);
    }

    @Test
    void secondGuarantorIsRejectedBeforeAnAccountNumberIsMinted() {
        List<AssignRoleRequest> roles = List.of(
                new AssignRoleRequest("CUST-001", RoleType.OWNER, true),
                new AssignRoleRequest("CUST-002", RoleType.GUARANTOR, false),
                new AssignRoleRequest("CUST-003", RoleType.GUARANTOR, false));

        assertThatThrownBy(() -> service.createAccount(request("RATE-12M", "INR", null, null, null, roles)))
                .isInstanceOf(RoleCardinalityViolationException.class);

        verify(accountNumberGenerator, never()).generate(anyString());
        verifyNoInteractions(ledgerService);
    }

    private FdAccount savedAccount() {
        ArgumentCaptor<FdAccount> captor = ArgumentCaptor.forClass(FdAccount.class);
        verify(accountRepository).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    private static List<AssignRoleRequest> owner() {
        return List.of(new AssignRoleRequest("CUST-001", RoleType.OWNER, true));
    }

    private static CreateFdAccountRequest request(String rateId, String currency, InterestType interestType,
            String compoundingFreq, String payoutFreq, List<AssignRoleRequest> roles) {
        return new CreateFdAccountRequest("CUST-001", "FD-REG", new BigDecimal("100000.00"), 12, rateId, null,
                currency, payoutFreq, compoundingFreq, interestType, MaturityInstruction.PAYOUT, roles, null, null, null);
    }
}

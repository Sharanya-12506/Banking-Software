package com.banklab.fdservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;

import com.banklab.fdservice.client.NotificationClient;
import com.banklab.fdservice.client.SavingsUpstreamClient;
import com.banklab.fdservice.client.SavingsUpstreamClient.CurrentUser;
import com.banklab.fdservice.client.StackedRate;
import com.banklab.fdservice.dto.AssignRoleRequest;
import com.banklab.fdservice.dto.CreateFdAccountRequest;
import com.banklab.fdservice.dto.FdAccount;
import com.banklab.fdservice.dto.FdOpenRequestView;
import com.banklab.fdservice.dto.FundingSource;
import com.banklab.fdservice.dto.InterestType;
import com.banklab.fdservice.dto.MaturityInstruction;
import com.banklab.fdservice.dto.RoleType;
import com.banklab.fdservice.entity.FdOpenRequest;
import com.banklab.fdservice.repository.FdOpenRequestRepository;
import com.banklab.fdservice.service.SavingsAccountService.Caller;

import tools.jackson.databind.json.JsonMapper;

/** Customers request an FD; nothing is booked until a bank officer or admin approves it. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class FdOpenRequestServiceTest {

    private static final Caller CUSTOMER = new Caller("lakshmi", "CUSTOMER", "token");
    private static final Caller OTHER_CUSTOMER = new Caller("ravi", "CUSTOMER", "other-token");
    private static final Caller OFFICER = new Caller("officer", "BANK_OFFICER", "staff-token");

    @Mock private FdOpenRequestRepository requests;
    @Mock private FdAccountService fdAccounts;
    @Mock private SavingsUpstreamClient upstream;
    @Mock private BusinessClockService clock;
    @Mock private NotificationClient notifications;

    private FdOpenRequestService service;

    @BeforeEach
    void setUp() {
        service = new FdOpenRequestService(requests, fdAccounts, upstream, clock, notifications, JsonMapper.builder().build());
        when(upstream.currentUser("token")).thenReturn(new CurrentUser("lakshmi", "CUSTOMER", "CUST1"));
        when(upstream.currentUser("other-token")).thenReturn(new CurrentUser("ravi", "CUSTOMER", "CUST2"));
        when(clock.currentBusinessDate()).thenReturn(LocalDate.parse("2026-10-25"));
        when(fdAccounts.checkBookable(any(CreateFdAccountRequest.class), any())).thenReturn(new StackedRate(
                "FDLAB1-12-GEN", new BigDecimal("6.40"), java.util.Map.of("WOMEN", new BigDecimal("0.10")),
                new BigDecimal("6.50"), new BigDecimal("8.50"), false, new BigDecimal("6.50")));
        when(requests.save(any(FdOpenRequest.class))).thenAnswer(i -> {
            FdOpenRequest r = i.getArgument(0);
            r.setId(7L);
            return r;
        });
    }

    private static CreateFdAccountRequest request(String custId) {
        return new CreateFdAccountRequest(custId, "FDLAB1", new BigDecimal("25000"), 12, "LAB1-GENERAL", null, "INR",
                null, null, InterestType.COMPOUND, MaturityInstruction.PAYOUT,
                List.of(new AssignRoleRequest(custId, RoleType.OWNER, true)), FundingSource.SAVINGS, "SB0010000001", null);
    }

    private FdOpenRequest pending() {
        FdOpenRequest row = new FdOpenRequest();
        row.setId(7L);
        row.setCustId("CUST1");
        row.setProductCode("FDLAB1");
        row.setPrincipal(new BigDecimal("25000"));
        row.setRequestJson(JsonMapper.builder().build().writeValueAsString(request("CUST1")));
        row.setSts(FdOpenRequestService.PENDING_APPROVAL);
        when(requests.lockById(7L)).thenReturn(Optional.of(row));
        return row;
    }

    @Test
    void aCustomersRequestIsCheckedLikeABookingButNothingIsBooked() {
        FdOpenRequestView view = service.submit(CUSTOMER, request("CUST1"));

        assertThat(view.status()).isEqualTo("PENDING_APPROVAL");
        assertThat(view.custId()).isEqualTo("CUST1");
        assertThat(view.fundingAccountNum()).isEqualTo("SB0010000001");
        assertThat(view.requestedDate()).isEqualTo(LocalDate.parse("2026-10-25"));
        // the rate is worked out from the customer's own profile, not taken from the request's rateId
        verify(fdAccounts).checkBookable(any(CreateFdAccountRequest.class), eq(CUSTOMER));
        assertThat(view.rateId()).isEqualTo("FDLAB1-12-GEN");
        verify(fdAccounts, never()).createAccount(any(), any());
    }

    @Test
    void onlyCustomersRequestAndOnlyForThemselves() {
        assertThatThrownBy(() -> service.submit(CUSTOMER, request("CUST2")))
                .isInstanceOfSatisfying(SavingsAccountException.class, e -> assertThat(e.getCode()).isEqualTo("NOT_YOUR_ACCOUNT"));
        assertThatThrownBy(() -> service.submit(OFFICER, request("CUST1")))
                .isInstanceOfSatisfying(SavingsAccountException.class, e -> assertThat(e.getCode()).isEqualTo("CUSTOMERS_ONLY"));
        verify(requests, never()).save(any());
    }

    @Test
    void approvalBooksTheStoredRequestAsTheOfficer() {
        FdOpenRequest row = pending();
        FdAccount booked = mock(FdAccount.class);
        UUID fdaId = UUID.randomUUID();
        when(booked.fdaId()).thenReturn(fdaId.toString());
        when(booked.acctNum()).thenReturn("FD001000009");
        when(fdAccounts.createAccount(eq(request("CUST1")), eq(OFFICER))).thenReturn(booked);

        FdOpenRequestView view = service.approve(OFFICER, 7L);

        assertThat(view.status()).isEqualTo("APPROVED");
        assertThat(view.fdAcctNum()).isEqualTo("FD001000009");
        assertThat(row.getFdaId()).isEqualTo(fdaId);
        assertThat(row.getDecidedBy()).isEqualTo("officer");
    }

    @Test
    void aFailedBookingLeavesTheRequestPending() {
        FdOpenRequest row = pending();
        when(fdAccounts.createAccount(any(), any())).thenThrow(
                new SavingsAccountException(HttpStatus.CONFLICT, "INSUFFICIENT_BALANCE", "not enough"));

        assertThatThrownBy(() -> service.approve(OFFICER, 7L)).isInstanceOf(SavingsAccountException.class);
        assertThat(row.getSts()).isEqualTo("PENDING_APPROVAL");
    }

    @Test
    void customersCannotApproveAndDecidedRequestsCannotBeDecidedAgain() {
        FdOpenRequest row = pending();
        assertThatThrownBy(() -> service.approve(CUSTOMER, 7L))
                .isInstanceOfSatisfying(SavingsAccountException.class, e -> assertThat(e.getCode()).isEqualTo("STAFF_ONLY"));

        service.reject(OFFICER, 7L, "  Principal above your declared income  ");
        assertThat(row.getSts()).isEqualTo("REJECTED");
        assertThat(row.getRejectReason()).isEqualTo("Principal above your declared income");

        assertThatThrownBy(() -> service.approve(OFFICER, 7L))
                .isInstanceOfSatisfying(SavingsAccountException.class, e -> assertThat(e.getCode()).isEqualTo("REQUEST_NOT_PENDING"));
    }

    @Test
    void onlyTheRequestingCustomerCancelsAPendingRequest() {
        FdOpenRequest row = pending();
        assertThatThrownBy(() -> service.cancel(OTHER_CUSTOMER, 7L))
                .isInstanceOfSatisfying(SavingsAccountException.class, e -> assertThat(e.getCode()).isEqualTo("NOT_YOUR_ACCOUNT"));
        assertThatThrownBy(() -> service.cancel(OFFICER, 7L))
                .isInstanceOfSatisfying(SavingsAccountException.class, e -> assertThat(e.getCode()).isEqualTo("CUSTOMERS_ONLY"));

        service.cancel(CUSTOMER, 7L);
        assertThat(row.getSts()).isEqualTo("CANCELLED");
    }

    @Test
    void aCustomerListsOnlyTheirOwnRequests() {
        FdOpenRequest row = pending();
        when(requests.findByCustIdOrderByIdDesc("CUST1")).thenReturn(List.of(row));
        assertThat(service.list(CUSTOMER, null)).extracting(FdOpenRequestView::custId).containsExactly("CUST1");
        verify(requests, never()).findAllByOrderByIdDesc();
    }
}

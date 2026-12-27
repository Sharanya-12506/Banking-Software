package com.banklab.fdservice.service;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.banklab.fdservice.client.NotificationClient;
import com.banklab.fdservice.client.SavingsUpstreamClient;
import com.banklab.fdservice.client.StackedRate;
import com.banklab.fdservice.dto.CreateFdAccountRequest;
import com.banklab.fdservice.dto.FdAccount;
import com.banklab.fdservice.dto.FdOpenRequestView;
import com.banklab.fdservice.dto.FundingSource;
import com.banklab.fdservice.entity.FdOpenRequest;
import com.banklab.fdservice.repository.FdOpenRequestRepository;
import com.banklab.fdservice.service.SavingsAccountService.Caller;
import com.banklab.fdservice.time.BusinessTime;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.ObjectMapper;

/**
 * Customers open FDs by request: the request is checked like a booking (product, the rate for the customer's
 * categories, funding account and balance) but nothing is booked or debited. On approval the rate is worked out
 * again, at the approval date's rates. A bank officer or admin then approves it, which books the FD
 * exactly as staff would (opening on the approval business date, debiting savings then), or rejects it with a
 * reason. The customer can cancel a request that is still waiting. Staff open FDs directly via POST /fd-accounts.
 */
@Service
@RequiredArgsConstructor
public class FdOpenRequestService {

    public static final String PENDING_APPROVAL = "PENDING_APPROVAL";
    public static final String APPROVED = "APPROVED";
    public static final String REJECTED = "REJECTED";
    public static final String CANCELLED = "CANCELLED";

    private final FdOpenRequestRepository requests;
    private final FdAccountService fdAccounts;
    private final SavingsUpstreamClient upstream;
    private final BusinessClockService businessClock;
    private final NotificationClient notifications;
    private final ObjectMapper json;

    @Transactional
    public FdOpenRequestView submit(Caller caller, CreateFdAccountRequest request) {
        if (caller == null || caller.isStaff()) {
            throw new SavingsAccountException(HttpStatus.FORBIDDEN, "CUSTOMERS_ONLY",
                    "Only customers request an FD; bank staff open one directly");
        }
        String own = ownCustId(caller);
        if (!own.equals(request.custId().trim())) {
            throw new SavingsAccountException(HttpStatus.FORBIDDEN, "NOT_YOUR_ACCOUNT",
                    "You can only request an FD for yourself");
        }
        // checked like a booking; the rate is worked out from the customer's profile, never taken from the request
        StackedRate quote = fdAccounts.checkBookable(request, caller);

        FdOpenRequest row = new FdOpenRequest();
        row.setCustId(own);
        row.setProductCode(request.productCode().trim().toUpperCase());
        row.setRateId(quote.baseRateId());
        row.setPrincipal(request.principal());
        row.setCcyCd(StringUtils.hasText(request.currencyCode()) ? request.currencyCode().trim().toUpperCase() : null);
        row.setTenureMonths(request.tenureMonths());
        boolean fromSavings = request.fundingSource() == FundingSource.SAVINGS;
        row.setFundingSource(fromSavings ? FundingSource.SAVINGS.name() : FundingSource.EXTERNAL.name());
        row.setFundingSavingsAcct(fromSavings ? request.fundingAccountNum().trim() : null);
        row.setPayoutSavingsAcct(StringUtils.hasText(request.payoutAccountNum()) ? request.payoutAccountNum().trim() : null);
        row.setMaturityInstruction(request.maturityInstruction() == null ? null : request.maturityInstruction().name());
        row.setRequestJson(toJson(request));
        row.setSts(PENDING_APPROVAL);
        row.setRequestedBy(caller.username());
        row.setRequestedAt(BusinessTime.now());
        row.setRequestedDate(businessClock.currentBusinessDate());
        FdOpenRequest saved = requests.save(row);
        notifications.notifySafely(own, "FDREQ-" + saved.getId(), "We received your fixed deposit request",
                "Your request to open a " + saved.getProductCode() + " fixed deposit of " + saved.getPrincipal().toPlainString()
                        + " is waiting for a bank officer to approve it.");
        return view(saved);
    }

    /** Staff: every request, or only those in {@code status}. A customer: only their own. */
    @Transactional(readOnly = true)
    public List<FdOpenRequestView> list(Caller caller, String status) {
        if (caller == null) {
            throw new SavingsAccountException(HttpStatus.UNAUTHORIZED, "LOGIN_REQUIRED", "Sign in to see FD requests");
        }
        List<FdOpenRequest> rows;
        if (caller.isStaff()) {
            rows = StringUtils.hasText(status) ? requests.findByStsOrderByIdAsc(status.trim().toUpperCase())
                    : requests.findAllByOrderByIdDesc();
        } else {
            String own = ownCustId(caller);
            rows = requests.findByCustIdOrderByIdDesc(own).stream()
                    .filter(r -> !StringUtils.hasText(status) || r.getSts().equalsIgnoreCase(status.trim()))
                    .toList();
        }
        return rows.stream().map(FdOpenRequestService::view).toList();
    }

    /**
     * Books the FD as the approving officer. Every booking rule runs again (the product may have been withdrawn,
     * the balance may have dropped); if one fails, nothing is saved and the request stays pending.
     */
    @Transactional
    public FdOpenRequestView approve(Caller caller, Long id) {
        requireStaff(caller, "Only a bank officer or admin can approve FD requests");
        FdOpenRequest row = lockPending(id);
        FdAccount created = fdAccounts.createAccount(fromJson(row.getRequestJson()), caller);
        row.setSts(APPROVED);
        row.setDecidedBy(caller.username());
        row.setDecidedAt(BusinessTime.now());
        row.setFdaId(java.util.UUID.fromString(created.fdaId()));
        row.setFdAcctNum(created.acctNum());
        return view(row);
    }

    @Transactional
    public FdOpenRequestView reject(Caller caller, Long id, String reason) {
        requireStaff(caller, "Only a bank officer or admin can reject FD requests");
        FdOpenRequest row = lockPending(id);
        row.setSts(REJECTED);
        row.setDecidedBy(caller.username());
        row.setDecidedAt(BusinessTime.now());
        row.setRejectReason(reason.trim());
        notifications.notifySafely(row.getCustId(), "FDREQ-REJ-" + row.getId(), "Your fixed deposit request was not approved",
                "Your request to open a " + row.getProductCode() + " fixed deposit was rejected: " + row.getRejectReason());
        return view(row);
    }

    /** The customer withdraws their own request while it is still waiting. */
    @Transactional
    public FdOpenRequestView cancel(Caller caller, Long id) {
        if (caller == null || caller.isStaff()) {
            throw new SavingsAccountException(HttpStatus.FORBIDDEN, "CUSTOMERS_ONLY",
                    "Only the customer who made a request can cancel it; staff reject it instead");
        }
        FdOpenRequest row = lockPending(id);
        if (!row.getCustId().equals(ownCustId(caller))) {
            throw new SavingsAccountException(HttpStatus.FORBIDDEN, "NOT_YOUR_ACCOUNT", "This request belongs to another customer");
        }
        row.setSts(CANCELLED);
        row.setDecidedBy(caller.username());
        row.setDecidedAt(BusinessTime.now());
        return view(row);
    }

    private FdOpenRequest lockPending(Long id) {
        FdOpenRequest row = requests.lockById(id).orElseThrow(() -> new SavingsAccountException(HttpStatus.NOT_FOUND,
                "REQUEST_NOT_FOUND", "FD request " + id + " not found"));
        if (!PENDING_APPROVAL.equals(row.getSts())) {
            throw new SavingsAccountException(HttpStatus.CONFLICT, "REQUEST_NOT_PENDING",
                    "FD request " + id + " is already " + row.getSts());
        }
        return row;
    }

    private String ownCustId(Caller caller) {
        String custId = upstream.currentUser(caller.token()).custId();
        if (!StringUtils.hasText(custId)) {
            throw new SavingsAccountException(HttpStatus.FORBIDDEN, "NO_CUSTOMER_PROFILE",
                    "Complete your customer profile before requesting an FD");
        }
        return custId;
    }

    private static void requireStaff(Caller caller, String message) {
        if (caller == null || !caller.isStaff()) {
            throw new SavingsAccountException(HttpStatus.FORBIDDEN, "STAFF_ONLY", message);
        }
    }

    private String toJson(CreateFdAccountRequest request) {
        return json.writeValueAsString(request);
    }

    private CreateFdAccountRequest fromJson(String value) {
        return json.readValue(value, CreateFdAccountRequest.class);
    }

    private static FdOpenRequestView view(FdOpenRequest r) {
        return new FdOpenRequestView(r.getId(), r.getCustId(), r.getProductCode(), r.getRateId(), r.getPrincipal(),
                r.getCcyCd(), r.getTenureMonths(), r.getFundingSource(), r.getFundingSavingsAcct(), r.getPayoutSavingsAcct(),
                r.getMaturityInstruction(), r.getSts(), r.getRequestedBy(), r.getRequestedAt(), r.getRequestedDate(),
                r.getDecidedBy(), r.getDecidedAt(), r.getRejectReason(), r.getFdaId() == null ? null : r.getFdaId().toString(),
                r.getFdAcctNum());
    }
}

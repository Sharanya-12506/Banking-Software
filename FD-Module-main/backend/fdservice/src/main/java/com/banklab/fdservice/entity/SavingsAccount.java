package com.banklab.fdservice.entity;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

/**
 * SB_ACCOUNTS (SBA) — a customer's savings account. Held in the currency of the customer's country,
 * so amounts carry 3 decimals (enough for KWD/JOD/BHD/OMR); SBA_CCY_DECIMALS says how many count.
 * The rate is snapshotted at opening from the Product & Pricing savings product (base + stacked extras).
 */
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
@EqualsAndHashCode(callSuper = false, onlyExplicitlyIncluded = true)
@Entity
@Table(name = "SB_ACCOUNTS")
public class SavingsAccount extends FdAuditableEntity {

    @EqualsAndHashCode.Include
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "SBA_ID")
    private Long sbaId;

    @Column(name = "SBA_ACCT_NUM", length = 20, unique = true)
    private String acctNum;

    @Column(name = "CUST_ID", length = 32, nullable = false)
    private String custId;

    @Column(name = "SBA_CUST_NAME_SNAP", length = 255)
    private String custNameSnap;

    @Column(name = "SBA_PRD_CODE", length = 20, nullable = false)
    private String prdCode;

    @Column(name = "SBA_CCY_CD", length = 3, nullable = false)
    private String ccyCd;

    @Column(name = "SBA_CCY_DECIMALS", nullable = false)
    private Integer ccyDecimals;

    @Column(name = "SBA_BALANCE", precision = 19, scale = 3, nullable = false)
    private BigDecimal balance;

    /** Interest earned since the last quarterly credit, kept unrounded until it is credited. */
    @Column(name = "SBA_ACCRUED_INT_AMT", precision = 19, scale = 6, nullable = false)
    private BigDecimal accruedIntAmt;

    @Column(name = "SBA_BASE_RT", precision = 9, scale = 6, nullable = false)
    private BigDecimal baseRt;

    @Column(name = "SBA_INT_RT", precision = 9, scale = 6, nullable = false)
    private BigDecimal intRt;

    /** Which extras made up SBA_INT_RT, e.g. "SENIOR_CITIZEN +0.50, WOMEN +0.25". */
    @Column(name = "SBA_RATE_EXTRAS", length = 255)
    private String rateExtras;

    /**
     * PENDING_APPROVAL until a bank officer or admin approves (ACTIVE) or rejects (REJECTED). A customer can ask
     * to close an ACTIVE account (CLOSURE_REQUESTED); staff then close it (CLOSED, final) or decline (back to ACTIVE).
     */
    @Column(name = "SBA_STS", length = 20, nullable = false)
    private String sts;

    /** The officer or admin who approved or rejected the account, and on which business date. */
    @Column(name = "SBA_DECIDED_BY", length = 64)
    private String decidedBy;

    @Column(name = "SBA_DECIDED_DT")
    private LocalDate decidedDt;

    @Column(name = "SBA_REJECT_REASON", length = 200)
    private String rejectReason;

    /** When the customer asked to close the account, and why (optional). */
    @Column(name = "SBA_CLOSE_REQ_DT")
    private LocalDate closeRequestedDt;

    @Column(name = "SBA_CLOSE_REQ_REASON", length = 200)
    private String closeRequestReason;

    /** Why staff declined the last closure request; shown to the customer. */
    @Column(name = "SBA_CLOSE_DECLINE_REASON", length = 200)
    private String closeDeclineReason;

    /** Who closed the account, and on which business date. */
    @Column(name = "SBA_CLOSED_BY", length = 64)
    private String closedBy;

    @Column(name = "SBA_CLOSED_DT")
    private LocalDate closedDt;

    @Column(name = "SBA_OPEN_DT", nullable = false)
    private LocalDate openDt;

    @Column(name = "SBA_LAST_ACCRUAL_DT")
    private LocalDate lastAccrualDt;

    @Column(name = "SBA_LAST_INT_CREDIT_DT")
    private LocalDate lastIntCreditDt;
}

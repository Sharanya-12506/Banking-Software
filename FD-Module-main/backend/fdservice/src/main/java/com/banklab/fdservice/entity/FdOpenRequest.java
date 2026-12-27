package com.banklab.fdservice.entity;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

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

/**
 * FD_OPEN_REQUESTS (FDOR) — a customer's request to open a fixed deposit, waiting for a bank officer or admin.
 * The full CreateFdAccountRequest is kept as JSON and booked unchanged on approval; the columns beside it are
 * copies for listing. Nothing is debited or posted until approval, so a rejected request needs no reversal.
 */
@Getter
@Setter
@NoArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@Entity
@Table(name = "FD_OPEN_REQUESTS")
public class FdOpenRequest {

    @EqualsAndHashCode.Include
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "FDOR_ID")
    private Long id;

    @Column(name = "CUST_ID", length = 32, nullable = false)
    private String custId;

    @Column(name = "FDOR_PRD_CODE", length = 20, nullable = false)
    private String productCode;

    @Column(name = "FDOR_RATE_ID", length = 20, nullable = false)
    private String rateId;

    @Column(name = "FDOR_PRINCIPAL_AMT", precision = 19, scale = 3, nullable = false)
    private BigDecimal principal;

    @Column(name = "FDOR_CCY_CD", length = 3)
    private String ccyCd;

    @Column(name = "FDOR_TENURE_MONTHS", nullable = false)
    private Integer tenureMonths;

    @Column(name = "FDOR_FUNDING_SOURCE", length = 10, nullable = false)
    private String fundingSource;

    @Column(name = "FDOR_FUNDING_SB_ACCT", length = 20)
    private String fundingSavingsAcct;

    @Column(name = "FDOR_PAYOUT_SB_ACCT", length = 20)
    private String payoutSavingsAcct;

    @Column(name = "FDOR_MAT_INSTRUCTION", length = 30)
    private String maturityInstruction;

    /** The CreateFdAccountRequest as submitted, booked as-is on approval. */
    @Column(name = "FDOR_REQUEST_JSON", length = 4000, nullable = false)
    private String requestJson;

    /** PENDING_APPROVAL, APPROVED, REJECTED or CANCELLED. */
    @Column(name = "FDOR_STS", length = 20, nullable = false)
    private String sts;

    @Column(name = "FDOR_REQUESTED_BY", length = 64, nullable = false)
    private String requestedBy;

    @Column(name = "FDOR_REQUESTED_TS", nullable = false)
    private LocalDateTime requestedAt;

    /** Business date the request was made (the FD itself opens on the approval date). */
    @Column(name = "FDOR_REQUESTED_DT", nullable = false)
    private LocalDate requestedDate;

    @Column(name = "FDOR_DECIDED_BY", length = 64)
    private String decidedBy;

    @Column(name = "FDOR_DECIDED_TS")
    private LocalDateTime decidedAt;

    @Column(name = "FDOR_REJECT_REASON", length = 255)
    private String rejectReason;

    @Column(name = "FDA_ID")
    private UUID fdaId;

    @Column(name = "FDOR_FD_ACCT_NUM", length = 20)
    private String fdAcctNum;
}

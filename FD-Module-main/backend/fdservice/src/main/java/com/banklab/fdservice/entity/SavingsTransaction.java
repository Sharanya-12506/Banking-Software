package com.banklab.fdservice.entity;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

/** SB_TRANSACTIONS (SBT) — write-once money movements on a savings account, with the balance before and after. */
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
@EqualsAndHashCode(callSuper = false, onlyExplicitlyIncluded = true)
@Entity
@Table(name = "SB_TRANSACTIONS")
public class SavingsTransaction extends FdAuditableEntity {

    @EqualsAndHashCode.Include
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "SBT_ID")
    private Long sbtId;

    @Column(name = "SBA_ID", nullable = false)
    private Long sbaId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "SBA_ID", insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "FK_SBT_SBA"))
    private SavingsAccount account;

    @Column(name = "SBT_TXN_TYP", length = 30, nullable = false)
    private String txnTyp;

    @Column(name = "SBT_DR_CR", length = 1, nullable = false)
    private String drCr;

    @Column(name = "SBT_AMT", precision = 19, scale = 3, nullable = false)
    private BigDecimal amt;

    @Column(name = "SBT_BAL_BEFORE", precision = 19, scale = 3, nullable = false)
    private BigDecimal balBefore;

    @Column(name = "SBT_BAL_AFTER", precision = 19, scale = 3, nullable = false)
    private BigDecimal balAfter;

    @Column(name = "SBT_CCY_CD", length = 3, nullable = false)
    private String ccyCd;

    @Column(name = "SBT_TXN_DT", nullable = false)
    private LocalDate txnDt;

    @Column(name = "SBT_TXN_TS", nullable = false)
    private LocalDateTime txnTs;

    /** The FD account number for FD funding and payouts. */
    @Column(name = "SBT_REF", length = 20)
    private String ref;

    @Column(name = "SBT_REMARKS", length = 255)
    private String remarks;
}

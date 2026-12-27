package com.banklab.fdservice.entity;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * FD_STATEMENTS: a snapshot of one account on one business date (principal, accrued interest, status).
 * Unique per account and date, so the statement job can be re-run without duplicating rows.
 */
@Entity
@Table(name = "FD_STATEMENTS",
        uniqueConstraints = @UniqueConstraint(name = "UK_FDST_ACCT_DT", columnNames = {"FDA_ID", "STMT_DATE"}))
@Getter
@Builder
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FdStatement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "STMT_ID")
    private Long stmtId;

    @Column(name = "FDA_ID", columnDefinition = "CHAR(36)", nullable = false)
    @JdbcTypeCode(SqlTypes.CHAR)
    private UUID fdaId;

    @Column(name = "STMT_DATE", nullable = false)
    private LocalDate stmtDate;

    @Column(name = "STMT_PRINCIPAL_BAL", precision = 19, scale = 3, nullable = false)
    private BigDecimal principalBal;

    @Column(name = "STMT_ACCRUED_INT", precision = 19, scale = 3, nullable = false)
    private BigDecimal accruedInt;

    @Column(name = "STMT_STS", length = 20, nullable = false)
    private String sts;

    @Column(name = "STMT_CREATED_AT", nullable = false)
    private LocalDateTime createdAt;
}

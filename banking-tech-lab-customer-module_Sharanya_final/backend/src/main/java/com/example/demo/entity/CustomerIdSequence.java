package com.example.demo.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;
import com.example.demo.time.BusinessTime;

/**
 * Customer id counter. Each new customer inserts one row; the database-generated auto-increment value becomes
 * the number in CUST_ID (CUST00000001, CUST00000002, ...). The database hands the numbers out, so concurrent
 * onboardings and multiple app instances can never get the same one. A rolled-back onboarding leaves a gap.
 */
@Entity
@Table(name = "CUSTOMER_ID_SEQ")
public class CustomerIdSequence {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "SEQ_ID")
    private Long seqId;

    @Column(name = "SEQ_CREATED_TS", nullable = false)
    private LocalDateTime seqCreatedTs = BusinessTime.now();

    public CustomerIdSequence() {
    }

    public Long getSeqId() { return seqId; }
    public LocalDateTime getSeqCreatedTs() { return seqCreatedTs; }
}

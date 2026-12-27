package com.banklab.fdservice.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.banklab.fdservice.entity.SavingsTransaction;

public interface SavingsTransactionRepository extends JpaRepository<SavingsTransaction, Long> {

    List<SavingsTransaction> findBySbaIdOrderBySbtIdDesc(Long sbaId);
}

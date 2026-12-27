package com.banklab.fdservice.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import com.banklab.fdservice.entity.SavingsAccount;

import jakarta.persistence.LockModeType;

public interface SavingsAccountRepository extends JpaRepository<SavingsAccount, Long> {

    Optional<SavingsAccount> findByAcctNum(String acctNum);

    /** Row-locked read for every balance change, so concurrent postings can't lose an update. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from SavingsAccount a where a.acctNum = :acctNum")
    Optional<SavingsAccount> lockByAcctNum(String acctNum);

    List<SavingsAccount> findByCustIdOrderBySbaIdAsc(String custId);

    long countByCustIdAndStsNotIn(String custId, Collection<String> sts);

    List<SavingsAccount> findByStsIn(Collection<String> sts);

    List<SavingsAccount> findByStsOrderBySbaIdAsc(String sts);
}

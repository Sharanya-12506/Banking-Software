package com.banklab.fdservice.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import com.banklab.fdservice.entity.FdOpenRequest;

import jakarta.persistence.LockModeType;

public interface FdOpenRequestRepository extends JpaRepository<FdOpenRequest, Long> {

    /** Row-locked read for approve / reject / cancel, so two officers can't decide the same request at once. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from FdOpenRequest r where r.id = :id")
    Optional<FdOpenRequest> lockById(Long id);

    List<FdOpenRequest> findByCustIdOrderByIdDesc(String custId);

    List<FdOpenRequest> findByStsOrderByIdAsc(String sts);

    List<FdOpenRequest> findAllByOrderByIdDesc();
}

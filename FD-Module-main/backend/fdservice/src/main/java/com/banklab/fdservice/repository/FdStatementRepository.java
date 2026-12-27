package com.banklab.fdservice.repository;

import com.banklab.fdservice.entity.FdStatement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface FdStatementRepository extends JpaRepository<FdStatement, Long> {

    boolean existsByFdaIdAndStmtDate(UUID fdaId, LocalDate stmtDate);

    List<FdStatement> findByFdaIdOrderByStmtDateDesc(UUID fdaId);
}

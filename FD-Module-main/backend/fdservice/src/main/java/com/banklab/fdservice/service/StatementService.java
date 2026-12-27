package com.banklab.fdservice.service;

import com.banklab.fdservice.entity.FdAccount;
import com.banklab.fdservice.entity.FdStatement;
import com.banklab.fdservice.repository.FdAccountRepository;
import com.banklab.fdservice.repository.FdStatementRepository;
import com.banklab.fdservice.time.BusinessTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Writes one statement snapshot per account per business date (lab manual L17, "statement generation"). */
@Service
public class StatementService {

    private final FdAccountRepository accountRepository;
    private final FdStatementRepository statementRepository;

    public StatementService(FdAccountRepository accountRepository, FdStatementRepository statementRepository) {
        this.accountRepository = accountRepository;
        this.statementRepository = statementRepository;
    }

    /**
     * Snapshot for one account on the business date. Accounts already snapshotted for that date are skipped,
     * so re-running the job never duplicates a statement. Runs in its own transaction, so one account's
     * failure cannot undo the others.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean snapshot(UUID fdaId, LocalDate businessDate) {
        if (statementRepository.existsByFdaIdAndStmtDate(fdaId, businessDate)) {
            return false;
        }
        FdAccount account = accountRepository.findById(fdaId).orElseThrow(() -> new FdAccountNotFoundException(fdaId));
        BigDecimal principal = account.getPrincipalBal() != null ? account.getPrincipalBal() : BigDecimal.ZERO;
        BigDecimal accrued = account.getAccruedIntAmt() != null ? account.getAccruedIntAmt() : BigDecimal.ZERO;
        statementRepository.save(FdStatement.builder()
                .fdaId(fdaId)
                .stmtDate(businessDate)
                .principalBal(principal)
                .accruedInt(accrued)
                .sts(account.getSts())
                .createdAt(BusinessTime.now())
                .build());
        return true;
    }

    @Transactional(readOnly = true)
    public List<FdStatement> listFor(UUID fdaId) {
        return statementRepository.findByFdaIdOrderByStmtDateDesc(fdaId);
    }
}

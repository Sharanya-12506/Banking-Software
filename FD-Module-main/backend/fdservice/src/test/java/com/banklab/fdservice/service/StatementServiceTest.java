package com.banklab.fdservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.banklab.fdservice.entity.FdAccount;
import com.banklab.fdservice.entity.FdStatement;
import com.banklab.fdservice.repository.FdAccountRepository;
import com.banklab.fdservice.repository.FdStatementRepository;

@ExtendWith(MockitoExtension.class)
class StatementServiceTest {

    private static final LocalDate DATE = LocalDate.parse("2026-10-17");

    @Mock
    private FdAccountRepository accounts;
    @Mock
    private FdStatementRepository statements;

    @Test
    void a_snapshot_is_written_once_for_an_account_and_date() {
        UUID fdaId = UUID.randomUUID();
        FdAccount account = org.mockito.Mockito.mock(FdAccount.class);
        when(account.getPrincipalBal()).thenReturn(new BigDecimal("75000.00"));
        when(account.getAccruedIntAmt()).thenReturn(new BigDecimal("120.50"));
        when(account.getSts()).thenReturn("ACTIVE");
        when(statements.existsByFdaIdAndStmtDate(fdaId, DATE)).thenReturn(false);
        when(accounts.findById(fdaId)).thenReturn(Optional.of(account));

        boolean written = new StatementService(accounts, statements).snapshot(fdaId, DATE);

        assertThat(written).isTrue();
        verify(statements).save(any(FdStatement.class));
    }

    @Test
    void a_second_run_for_the_same_date_writes_nothing() {
        UUID fdaId = UUID.randomUUID();
        when(statements.existsByFdaIdAndStmtDate(fdaId, DATE)).thenReturn(true);

        boolean written = new StatementService(accounts, statements).snapshot(fdaId, DATE);

        assertThat(written).isFalse();
        verify(statements, never()).save(any());
    }
}

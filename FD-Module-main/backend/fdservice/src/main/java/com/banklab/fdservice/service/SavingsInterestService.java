package com.banklab.fdservice.service;

import java.time.LocalDate;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.banklab.fdservice.entity.SavingsAccount;
import com.banklab.fdservice.repository.SavingsAccountRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Savings interest the SBI way: worked out every day on the day's closing balance (daily product,
 * rate / 365) and credited quarterly, on the last day of March, June, September and December.
 * Runs inside end of day; each account is its own transaction and is skipped if already done for
 * the date, so a re-run or catch-up never double counts.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SavingsInterestService {

    private final SavingsAccountRepository accounts;
    private final SavingsAccountService savings;
    private final TransactionTemplate tx;

    public void run(LocalDate businessDate) {
        int done = 0;
        for (SavingsAccount row : accounts.findByStsIn(SavingsAccountService.EARNING)) {
            try {
                tx.executeWithoutResult(s -> accrue(row.getAcctNum(), businessDate));
                done++;
            } catch (RuntimeException e) {
                log.warn("Savings interest skipped for {} on {}: {}", row.getAcctNum(), businessDate, e.getMessage());
            }
        }
        log.info("Savings interest for {}: {} account(s)", businessDate, done);
    }

    private void accrue(String acctNum, LocalDate businessDate) {
        SavingsAccount account = accounts.lockByAcctNum(acctNum).orElseThrow();
        savings.accrueThrough(account, businessDate); // does nothing if already accrued for this date
        if (isQuarterEnd(businessDate)) {
            savings.creditInterest(account, businessDate);
        }
    }

    static boolean isQuarterEnd(LocalDate date) {
        return date.getMonthValue() % 3 == 0 && date.getDayOfMonth() == date.lengthOfMonth();
    }
}

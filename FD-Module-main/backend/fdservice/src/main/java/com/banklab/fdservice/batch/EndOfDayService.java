package com.banklab.fdservice.batch;

import java.time.LocalDate;
import java.util.concurrent.locks.ReentrantLock;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.banklab.fdservice.dto.BatchJobName;
import com.banklab.fdservice.dto.BatchRun;
import com.banklab.fdservice.dto.BatchRunStatus;
import com.banklab.fdservice.dto.EndOfDayResult;
import com.banklab.fdservice.dto.EodStatus;
import com.banklab.fdservice.entity.FdBusinessClock;
import com.banklab.fdservice.service.BusinessClockService;
import com.banklab.fdservice.service.FdAccountMapper;
import com.banklab.fdservice.service.SavingsInterestService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * One end-of-day cycle for the current business date from FD_BUSINESS_CLOCK:
 * ACCRUAL, then MATURITY, then savings interest, then (if neither failed and auto-advance is on) roll the
 * clock forward a day, starting it at 00:00:00 if the business clock hasn't got there yet. A FAILED cycle leaves the date where it is, so the next run
 * repeats it — safe, because both jobs are idempotent per account. PARTIAL counts as
 * done: skipped accounts are retried by the next day's run.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EndOfDayService {

    private final BusinessClockService businessClock;
    private final BatchJobService batchJobService;
    private final SavingsInterestService savingsInterest;

    /**
     * Serializes whole EOD cycles. BatchJobService only locks one job at a time, so
     * without this a cron EOD and a manual EOD could interleave between ACCRUAL and
     * MATURITY and both advance the clock.
     */
    private final ReentrantLock eodLock = new ReentrantLock();

    @Value("${fd.business-clock.auto-advance-after-eod}")
    private boolean autoAdvance;

    /**
     * Moves the business date forward to {@code target} (time travel): runs end of day
     * (accrual, maturity, savings interest) for every day from the current business date
     * up to the day before {@code target}, then lands on {@code target} at 00:00:00.
     * Stops at the first failed day and leaves the clock there.
     */
    public FdBusinessClock moveTo(LocalDate target) {
        if (!eodLock.tryLock()) {
            throw new BatchJobAlreadyRunningException("End of day is already running; retry once it finishes");
        }
        try {
            businessClock.requireForward(target);
            LocalDate day;
            while ((day = businessClock.currentBusinessDate()).isBefore(target)) {
                EndOfDayResult result = runEndOfDayLocked();
                if (!result.clock().businessDate().isAfter(day)) {
                    throw new EndOfDayFailedException(day);
                }
            }
            return businessClock.getClock();
        } finally {
            eodLock.unlock();
        }
    }

    public EndOfDayResult runEndOfDay() {
        if (!eodLock.tryLock()) {
            throw new BatchJobAlreadyRunningException("End of day is already running; retry once it finishes");
        }
        try {
            return runEndOfDayLocked();
        } finally {
            eodLock.unlock();
        }
    }

    private EndOfDayResult runEndOfDayLocked() {
        LocalDate businessDate = businessClock.currentBusinessDate();
        businessClock.markEod(EodStatus.RUNNING);

        BatchRun accrual;
        BatchRun maturity;
        try {
            accrual = batchJobService.run(BatchJobName.ACCRUAL, businessDate);
            maturity = batchJobService.run(BatchJobName.MATURITY, businessDate);
        } catch (RuntimeException e) {
            businessClock.markEod(EodStatus.FAILED);
            throw e;
        }

        boolean failed = accrual.status() == BatchRunStatus.FAILED || maturity.status() == BatchRunStatus.FAILED;
        if (!failed) {
            savingsInterest.run(businessDate); // after MATURITY, so the day's FD payouts earn savings interest
        }
        businessClock.markEod(failed ? EodStatus.FAILED : EodStatus.COMPLETED);
        if (!failed && autoAdvance) {
            businessClock.advance(1);
        }
        log.info("EOD for {} {}; accrual={}, maturity={}", businessDate, failed ? "FAILED" : "completed",
                accrual.status(), maturity.status());
        return new EndOfDayResult(businessDate, accrual, maturity,
                FdAccountMapper.toResponse(businessClock.getClock()));
    }
}

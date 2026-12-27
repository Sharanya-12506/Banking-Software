package com.banklab.fdservice.batch;

import java.time.LocalDate;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.banklab.fdservice.dto.EndOfDayResult;
import com.banklab.fdservice.service.BusinessClockService;
import com.banklab.fdservice.time.BusinessTime;

import lombok.extern.slf4j.Slf4j;

/**
 * The nightly end-of-day trigger, on the business clock rather than a wall-clock zone:
 * checked every {@code fd.batch.eod-check-ms} (1 s), it fires once the business time
 * passes midnight.
 *
 * At 00:00 on 14 Sep (business time) the business date is still the 13th, so one EOD
 * cycle runs for 13 Sep — accruing that day's interest — and moves the business date to
 * the 14th. If the service was down for some nights, every missed business date is
 * replayed in order until the business date reaches today. Disable with
 * {@code fd.batch.scheduler.enabled=false}; the manual endpoints keep working.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "fd.batch.scheduler.enabled", havingValue = "true")
public class EndOfDayScheduler {

    /** Safety stop for a clock that is years behind. */
    private static final int MAX_CATCH_UP_CYCLES = 3660;
    /** Re-read the clock row this often, so a change made straight in the database is seen. */
    private static final long RELOAD_MS = 60_000;
    /** After a failed cycle, wait this long (real time) before trying again. */
    private static final long RETRY_AFTER_FAILURE_MS = 5 * 60_000;

    private final EndOfDayService endOfDayService;
    private final BusinessClockService businessClock;
    private long lastReload;
    private long retryAfter;

    public EndOfDayScheduler(EndOfDayService endOfDayService, BusinessClockService businessClock) {
        this.endOfDayService = endOfDayService;
        this.businessClock = businessClock;
    }

    @Scheduled(fixedDelayString = "${fd.batch.eod-check-ms:1000}")
    public void runScheduledEndOfDay() {
        long now = System.currentTimeMillis();
        if (now - lastReload >= RELOAD_MS) {
            businessClock.getClock();
            lastReload = now;
        }
        LocalDate today = BusinessTime.today();
        if (now < retryAfter || !BusinessTime.businessDate().isBefore(today)) {
            return;
        }
        catchUpTo(today);
        if (businessClock.currentBusinessDate().isBefore(today)) {
            retryAfter = now + RETRY_AFTER_FAILURE_MS; // a cycle failed; don't retry every second
        }
    }

    /**
     * Runs EOD cycles until the business date reaches {@code today}; returns how many ran.
     * Stops at the first cycle that doesn't move the business date forward (a FAILED job
     * or auto-advance switched off); the scheduler retries it a few minutes later. Does nothing when the
     * business date is already on or after today.
     */
    public int catchUpTo(LocalDate today) {
        int cycles = 0;
        try {
            while (cycles < MAX_CATCH_UP_CYCLES && businessClock.currentBusinessDate().isBefore(today)) {
                LocalDate processing = businessClock.currentBusinessDate();
                EndOfDayResult result = endOfDayService.runEndOfDay();
                cycles++;
                if (!result.clock().businessDate().isAfter(processing)) {
                    log.error("EOD for {} did not complete; stopping until the next trigger", processing);
                    break;
                }
            }
            log.info("Scheduled EOD ran {} cycle(s); business date is now {}", cycles,
                    businessClock.currentBusinessDate());
        } catch (RuntimeException e) {
            // Never let an exception kill the scheduler thread; the next trigger retries.
            log.error("Scheduled EOD failed after {} cycle(s)", cycles, e);
        }
        return cycles;
    }
}

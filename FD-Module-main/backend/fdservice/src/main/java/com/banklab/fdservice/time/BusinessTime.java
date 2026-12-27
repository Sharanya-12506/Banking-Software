package com.banklab.fdservice.time;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/**
 * The one "now" for business data: the business clock (FD_BUSINESS_CLOCK), which is the
 * real clock plus an offset that only grows. Moving the business date forward sets the
 * offset so the new day starts at 00:00:00; from there it ticks like a normal clock, and
 * the end-of-day run fires when it passes midnight.
 *
 * <p>Static so JPA audit callbacks can use it. {@code BusinessClockService} keeps it in
 * step with the clock row. Security timers (JWT, service tokens) stay on the real clock.
 */
public final class BusinessTime {

    private static volatile long offsetMs;
    private static volatile LocalDate businessDate;

    private BusinessTime() {
    }

    /** Business date and time: the real time plus the clock offset. */
    public static LocalDateTime now() {
        return LocalDateTime.now().plus(offsetMs, ChronoUnit.MILLIS);
    }

    /** The calendar date on the business clock. */
    public static LocalDate today() {
        return now().toLocalDate();
    }

    /**
     * The open business day (FD_BUSINESS_CLOCK.BUSINESS_DT): the day whose end of day has
     * not run yet. Behind {@link #today()} only between the business midnight and the end
     * of day that closes it.
     */
    public static LocalDate businessDate() {
        LocalDate d = businessDate;
        return d != null ? d : today();
    }

    public static void update(LocalDate date, long offset) {
        businessDate = date;
        offsetMs = offset;
    }
}

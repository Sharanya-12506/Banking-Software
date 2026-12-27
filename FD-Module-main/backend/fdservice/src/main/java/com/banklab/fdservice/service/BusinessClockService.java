package com.banklab.fdservice.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.banklab.fdservice.dto.EodStatus;
import com.banklab.fdservice.entity.FdBusinessClock;
import com.banklab.fdservice.repository.FdBusinessClockRepository;
import com.banklab.fdservice.time.BusinessTime;

import lombok.RequiredArgsConstructor;

/**
 * Reads and moves FD_BUSINESS_CLOCK. This is the only source of "today" for booking,
 * batch runs and withdrawals (ERD P4), and of the business time every ManiVault service
 * follows (real time plus FDBC_TIME_OFST_MS). The row is created on first use from
 * {@code fd.business-clock.seed-date}, or the system date if that's blank.
 */
@Service
@RequiredArgsConstructor
public class BusinessClockService {

    private static final long MS_PER_DAY = 86_400_000L;

    private final FdBusinessClockRepository repository;

    @Value("${fd.business-clock.entity-cd}")
    private String entityCd;

    @Value("${fd.business-clock.seed-date:}")
    private String seedDate;

    /** Loads the business date into {@link BusinessTime} so timestamps follow it from the start. */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void loadBusinessTime() {
        getOrSeed();
    }

    @Transactional
    public LocalDate currentBusinessDate() {
        return getOrSeed().getBusinessDt();
    }

    @Transactional
    public FdBusinessClock getClock() {
        return getOrSeed();
    }

    /**
     * Refuses a move that isn't forward: {@code businessDate} must be after the current
     * business date. The move itself (end of day for every day passed, landing at
     * 00:00:00) is {@code EndOfDayService.moveTo}.
     */
    @Transactional
    public void requireForward(LocalDate businessDate) {
        LocalDate current = lockOrSeed().getBusinessDt();
        if (!businessDate.isAfter(current)) {
            throw new BusinessDateNotForwardException(businessDate, current);
        }
    }

    /**
     * Pins the business date with no direction check and no end of day; the business time
     * becomes that date with the real time of day. For tests and internal use only; the API
     * goes through {@code EndOfDayService.moveTo}.
     */
    @Transactional
    public FdBusinessClock setBusinessDate(LocalDate businessDate) {
        FdBusinessClock clock = lockOrSeed();
        moveDate(clock, businessDate);
        clock.setTimeOfstMs(ChronoUnit.DAYS.between(LocalDate.now(), businessDate) * MS_PER_DAY);
        clock.stampAudit(FdLedgerService.API_USER, "U");
        return track(clock);
    }

    /**
     * Opens the business day {@code days} later (end of day calls this after closing a
     * day). If the business clock hasn't reached that day yet, it jumps to 00:00:00 of it;
     * at the business midnight it is already there and keeps ticking.
     */
    @Transactional
    public FdBusinessClock advance(int days) {
        if (days < 1) {
            throw new IllegalArgumentException("days must be at least 1");
        }
        FdBusinessClock clock = lockOrSeed();
        LocalDate next = clock.getBusinessDt().plusDays(days);
        moveDate(clock, next);
        LocalDateTime now = LocalDateTime.now();
        long offset = offsetMs(clock);
        LocalDateTime dayStart = next.atStartOfDay();
        if (now.plus(offset, ChronoUnit.MILLIS).isBefore(dayStart)) {
            offset = ChronoUnit.MILLIS.between(now, dayStart);
        }
        clock.setTimeOfstMs(offset);
        clock.stampAudit(FdLedgerService.API_USER, "U");
        return track(clock);
    }

    @Transactional
    public FdBusinessClock markEod(EodStatus status) {
        FdBusinessClock clock = lockOrSeed();
        clock.setEodSts(status.name());
        if (status == EodStatus.COMPLETED || status == EodStatus.FAILED) {
            clock.setLastEodTs(BusinessTime.now());
        }
        clock.stampAudit(FdLedgerService.BATCH_USER, "U");
        return clock;
    }

    /** The business date and time on {@code clock}: the real time plus its offset. */
    public static LocalDateTime businessNow(FdBusinessClock clock) {
        return LocalDateTime.now().plus(offsetMs(clock), ChronoUnit.MILLIS);
    }

    private static long offsetMs(FdBusinessClock clock) {
        Long stored = clock.getTimeOfstMs();
        return stored != null ? stored : ChronoUnit.DAYS.between(LocalDate.now(), clock.getBusinessDt()) * MS_PER_DAY;
    }

    private static void moveDate(FdBusinessClock clock, LocalDate businessDate) {
        clock.setPrevBusinessDt(clock.getBusinessDt());
        clock.setBusinessDt(businessDate);
        clock.setEodSts(EodStatus.OPEN.name());
        clock.setEfctvDt(businessDate);
    }

    private FdBusinessClock getOrSeed() {
        return track(repository.findById(entityCd).orElseGet(this::seed));
    }

    private FdBusinessClock lockOrSeed() {
        return track(repository.lockByEntityCd(entityCd).orElseGet(this::seed));
    }

    private static FdBusinessClock track(FdBusinessClock clock) {
        BusinessTime.update(clock.getBusinessDt(), offsetMs(clock));
        return clock;
    }

    private FdBusinessClock seed() {
        LocalDate initial = StringUtils.hasText(seedDate) ? LocalDate.parse(seedDate.trim()) : LocalDate.now();
        FdBusinessClock clock = FdBusinessClock.builder()
                .entityCd(entityCd)
                .businessDt(initial)
                .eodSts(EodStatus.OPEN.name())
                .efctvDt(initial)
                .build();
        clock.stampAudit(FdLedgerService.SYSTEM_USER, "C");
        return repository.saveAndFlush(clock);
    }
}

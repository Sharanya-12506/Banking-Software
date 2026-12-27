package com.banklab.fdservice.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * FD_BUSINESS_CLOCK as returned by /business-clock. {@code businessDateTime} is the
 * business date with the current time of day: the "now" every ManiVault service and
 * the portal follow.
 */
public record BusinessClockView(
        String entityCd,
        LocalDate businessDate,
        LocalDate previousBusinessDate,
        EodStatus eodStatus,
        LocalDateTime lastEodTs,
        LocalDateTime businessDateTime) {
}

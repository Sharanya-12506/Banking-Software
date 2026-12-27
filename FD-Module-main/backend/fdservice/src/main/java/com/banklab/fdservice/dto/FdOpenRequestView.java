package com.banklab.fdservice.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** A customer's request to open an FD, as /fd-open-requests returns it. fdaId / fdAcctNum are set once approved. */
public record FdOpenRequestView(
        Long requestId,
        String custId,
        String productCode,
        String rateId,
        BigDecimal principal,
        String currencyCode,
        Integer tenureMonths,
        String fundingSource,
        String fundingAccountNum,
        String payoutAccountNum,
        String maturityInstruction,
        String status,
        String requestedBy,
        LocalDateTime requestedAt,
        LocalDate requestedDate,
        String decidedBy,
        LocalDateTime decidedAt,
        String rejectReason,
        String fdaId,
        String fdAcctNum) {
}

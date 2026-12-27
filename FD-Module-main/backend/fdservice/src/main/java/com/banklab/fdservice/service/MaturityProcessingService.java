package com.banklab.fdservice.service;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.banklab.fdservice.client.NotificationClient;
import com.banklab.fdservice.dto.FdAccount;
import com.banklab.fdservice.dto.MaturityInstruction;
import com.banklab.fdservice.repository.FdAccountRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * What the MATURITY batch does with one FD that has reached its maturity date: follows its maturity instruction.
 * RENEW renews it into a new FD (same tenure, the day's rates and the customer's categories that day); PAYOUT, or a
 * renewal that can't go ahead (product no longer active, no rate, a service down), pays the maturity amount out and
 * closes it.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MaturityProcessingService {

    private final FdAccountRepository accountRepository;
    private final MaturityRenewalService renewals;
    private final InterestPostingService interestPosting;
    private final NotificationClient notifications;

    public void process(UUID fdaId, LocalDate businessDate) {
        String instruction = accountRepository.findById(fdaId).map(a -> a.getMatInstruction()).orElse(null);
        if (MaturityInstruction.RENEW.name().equals(instruction)) {
            try {
                FdAccount renewed = renewals.renewAtMaturity(fdaId, businessDate);
                notifyRenewed(fdaId, renewed);
                return;
            } catch (RuntimeException e) {
                log.warn("Automatic renewal of {} on {} failed ({}); paying it out instead", fdaId, businessDate,
                        e.getMessage());
            }
        }
        interestPosting.mature(fdaId, businessDate);
    }

    private void notifyRenewed(UUID oldId, FdAccount renewed) {
        String oldNumber = accountRepository.findById(oldId).map(a -> a.getAcctNum()).orElse(oldId.toString());
        notifications.notifySafely(renewed.custId(), "FDRENEW-" + oldId, "Your fixed deposit has been renewed",
                "Your fixed deposit " + oldNumber + " matured and was renewed as fixed deposit " + renewed.acctNum()
                        + ": " + renewed.principalAmt().toPlainString() + " " + renewed.currencyCode() + " for "
                        + renewed.tenureMonths() + " months at " + renewed.intRt().toPlainString()
                        + "% a year, maturing on " + renewed.matDt() + ".");
    }
}

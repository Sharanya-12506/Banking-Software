package com.banklab.fdservice.service;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.banklab.fdservice.dto.FdAccount;
import com.banklab.fdservice.repository.FdAccountRepository;

/**
 * Officer-triggered closure of a matured account (lab manual L19 "manual maturity closure"). It runs the same
 * maturity step as the nightly batch: the payout goes to the account's savings account (if it has one), the
 * account is closed and the customer is notified. It refuses accounts that are not yet matured.
 */
@Service
public class MaturityClosureService {

    private final InterestPostingService interestPosting;
    private final BusinessClockService businessClock;
    private final FdAccountRepository accountRepository;

    public MaturityClosureService(InterestPostingService interestPosting, BusinessClockService businessClock,
                                  FdAccountRepository accountRepository) {
        this.interestPosting = interestPosting;
        this.businessClock = businessClock;
        this.accountRepository = accountRepository;
    }

    public FdAccount close(UUID fdaId) {
        LocalDate businessDate = businessClock.currentBusinessDate();
        if (!interestPosting.mature(fdaId, businessDate)) {
            throw new AccountNotClosableException(fdaId, businessDate);
        }
        return FdAccountMapper.toResponse(accountRepository.findById(fdaId)
                .orElseThrow(() -> new FdAccountNotFoundException(fdaId)));
    }
}

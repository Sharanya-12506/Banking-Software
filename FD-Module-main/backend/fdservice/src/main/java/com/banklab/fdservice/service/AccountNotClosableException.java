package com.banklab.fdservice.service;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Manual closure was requested for an account that cannot be closed on this business date: not yet matured,
 * or no longer ACTIVE. Maps to 409 in GlobalExceptionHandler.
 */
public class AccountNotClosableException extends RuntimeException {

    public static final String CODE = "ACCOUNT_NOT_CLOSABLE";

    public AccountNotClosableException(UUID fdaId, LocalDate businessDate) {
        super("FD account " + fdaId + " cannot be closed on " + businessDate
                + ": it has not matured yet or is no longer active.");
    }
}

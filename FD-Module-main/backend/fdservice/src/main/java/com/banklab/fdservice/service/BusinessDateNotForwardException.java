package com.banklab.fdservice.service;

import java.time.LocalDate;

/**
 * The business clock was asked to move to a date that isn't after the current one.
 * Time travel only goes forward; going back would leave accruals, maturities and
 * payouts dated after the clock. Maps to 409.
 */
public class BusinessDateNotForwardException extends RuntimeException {

    public BusinessDateNotForwardException(LocalDate requested, LocalDate clock) {
        super("Business date can only move forward: " + requested
                + " is not after the current business date (" + clock + ")");
    }
}

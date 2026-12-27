package com.banklab.fdservice.batch;

import java.time.LocalDate;

/**
 * Moving the business date forward stopped because the end of day for {@code date}
 * failed; the clock stays on that day so the run can be retried. Maps to 409.
 */
public class EndOfDayFailedException extends RuntimeException {

    public EndOfDayFailedException(LocalDate date) {
        super("End of day for " + date + " failed, so the business date stays at " + date
                + ". Check the batch runs, then try again.");
    }
}

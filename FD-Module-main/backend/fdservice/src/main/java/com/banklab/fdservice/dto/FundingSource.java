package com.banklab.fdservice.dto;

/** Where an FD's principal comes from: debited from one of the customer's savings accounts, or paid in separately (cash/cheque). */
public enum FundingSource {
    SAVINGS,
    EXTERNAL
}

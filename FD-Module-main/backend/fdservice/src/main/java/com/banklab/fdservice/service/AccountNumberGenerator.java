package com.banklab.fdservice.service;

/** Pluggable FD account number generator (Lab Manual L12 §2). */
public interface AccountNumberGenerator {

    String generate(String branchCode);
}

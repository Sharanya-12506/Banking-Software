package com.banklab.fdservice.security;

/**
 * A customer asked for an account or listing that is not theirs. Maps to 403 in
 * GlobalExceptionHandler. A ResponseStatusException would be mapped to 401 here,
 * because Spring re-dispatches error responses without the caller's login.
 */
public class FdAccessDeniedException extends RuntimeException {

    public FdAccessDeniedException(String message) {
        super(message);
    }
}

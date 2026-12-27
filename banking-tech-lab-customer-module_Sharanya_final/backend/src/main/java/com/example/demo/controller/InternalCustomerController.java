package com.example.demo.controller;

import com.example.demo.dto.CustomerProfile;
import com.example.demo.exception.InvalidCredentialsException;
import com.example.demo.security.InternalKey;
import com.example.demo.service.CustomerService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Internal: other modules read a customer profile here with X-Internal-Key when no user is
 * behind the call, e.g. the FD service's maturity batch pricing an automatic renewal at the
 * customer's categories of the day. Permitted without a login in SecurityConfig; the key
 * check is what protects it.
 */
@RestController
@RequestMapping("/api/internal/customers")
public class InternalCustomerController {

    private final CustomerService customerService;
    private final String internalKey;

    public InternalCustomerController(CustomerService customerService, @Value("${app.internal.key:}") String internalKey) {
        this.customerService = customerService;
        this.internalKey = internalKey;
    }

    @GetMapping("/{custId}")
    public CustomerProfile get(@RequestHeader(value = "X-Internal-Key", required = false) String presented,
                               @PathVariable String custId) {
        if (!InternalKey.matches(internalKey, presented)) {
            throw new InvalidCredentialsException("Invalid internal key.");
        }
        return customerService.getForInternal(custId);
    }
}

package com.example.demo.controller;

import com.example.demo.dto.BulkGenerateResult;
import com.example.demo.dto.CreateCustomerRequest;
import com.example.demo.dto.CustomerPage;
import com.example.demo.dto.LinkCustomerRequest;
import com.example.demo.dto.CustomerProfile;
import com.example.demo.dto.SelfOnboardingRequest;
import com.example.demo.dto.UpdateCustomerRequest;
import com.example.demo.service.BulkCustomerService;
import com.example.demo.service.CustomerService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * /api/customer: core customer endpoints.
 * Role rules follow the swagger contract; POST /profile is the one addition (customer self-onboarding).
 */
@RestController
@RequestMapping("/api/customer")
public class CustomerController {

    private final CustomerService customerService;
    private final BulkCustomerService bulkService;

    public CustomerController(CustomerService customerService, BulkCustomerService bulkService) {
        this.customerService = customerService;
        this.bulkService = bulkService;
    }

    @PreAuthorize("hasRole('CUSTOMER')")
    @GetMapping("/profile")
    public CustomerProfile getOwnProfile() {
        return customerService.getOwnProfile();
    }

    @PreAuthorize("hasRole('CUSTOMER')")
    @PostMapping("/profile")
    public ResponseEntity<CustomerProfile> onboardSelf(@Valid @RequestBody SelfOnboardingRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(customerService.selfOnboard(request));
    }

    @PreAuthorize("hasRole('CUSTOMER')")
    @PostMapping("/profile/link")
    public CustomerProfile linkExisting(@Valid @RequestBody LinkCustomerRequest request) {
        return customerService.linkExisting(request);
    }

    @PreAuthorize("hasAnyRole('BANK_OFFICER','ADMIN')")
    @GetMapping
    public CustomerPage search(@RequestParam(required = false) String name,
                               @RequestParam(required = false) String status,
                               @RequestParam(defaultValue = "0") int page,
                               @RequestParam(defaultValue = "20") int size,
                               @RequestParam(required = false) String sortBy,
                               @RequestParam(defaultValue = "asc") String direction) {
        return customerService.search(name, status, page, size, sortBy, direction);
    }

    @PreAuthorize("hasAnyRole('BANK_OFFICER','ADMIN')")
    @PostMapping
    public ResponseEntity<CustomerProfile> create(@Valid @RequestBody CreateCustomerRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(customerService.createByStaff(request));
    }

    /** Fintech Lab 9 (CO5): generate N synthetic, fully populated customers for testing. ADMIN only, 1 to 5000. */
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/bulk-generate")
    public BulkGenerateResult bulkGenerate(@RequestParam int count) {
        return bulkService.generate(count);
    }

    @PreAuthorize("hasAnyRole('BANK_OFFICER','ADMIN')")
    @GetMapping("/{custId}")
    public CustomerProfile getById(@PathVariable String custId, @RequestParam(defaultValue = "false") boolean unmask) {
        return customerService.getById(custId, unmask);
    }

    @PreAuthorize("hasAnyRole('BANK_OFFICER','ADMIN')")
    @PutMapping("/{custId}")
    public CustomerProfile update(@PathVariable String custId, @Valid @RequestBody UpdateCustomerRequest request) {
        return customerService.update(custId, request);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/{custId}")
    public ResponseEntity<Void> delete(@PathVariable String custId) {
        customerService.delete(custId);
        return ResponseEntity.noContent().build();
    }
}

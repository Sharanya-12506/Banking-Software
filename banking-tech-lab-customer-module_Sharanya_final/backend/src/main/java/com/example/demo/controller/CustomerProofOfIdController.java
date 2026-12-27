package com.example.demo.controller;

import com.example.demo.dto.CustomerProofOfIdDto;
import com.example.demo.dto.CustomerProofOfIdRequest;
import com.example.demo.service.CustomerProofOfIdService;
import com.example.demo.service.ProfileChangeOtpService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * /api/customer/{custId}/proof-of-id. Role rules per the swagger contract; row-level ownership is enforced in the service.
 * Changes need a verified change OTP (X-Change-Token); onboarding saves KYC documents through the service, without one.
 */
@RestController
@RequestMapping("/api/customer/{custId}/proof-of-id")
public class CustomerProofOfIdController {

    private final CustomerProofOfIdService service;
    private final ProfileChangeOtpService changeOtp;

    public CustomerProofOfIdController(CustomerProofOfIdService service, ProfileChangeOtpService changeOtp) {
        this.service = service;
        this.changeOtp = changeOtp;
    }

    @PreAuthorize("hasAnyRole('CUSTOMER','BANK_OFFICER','ADMIN')")
    @GetMapping
    public List<CustomerProofOfIdDto> list(@PathVariable String custId, @RequestParam(defaultValue = "false") boolean unmask) {
        return service.list(custId, unmask);
    }

    @PreAuthorize("hasAnyRole('BANK_OFFICER','ADMIN')")
    @PostMapping
    public ResponseEntity<CustomerProofOfIdDto> add(@PathVariable String custId, @Valid @RequestBody CustomerProofOfIdRequest request,
                                                    @RequestHeader(value = ProfileChangeOtpService.TOKEN_HEADER, required = false) String changeToken) {
        changeOtp.require(custId, changeToken, null);
        CustomerProofOfIdDto saved = service.add(custId, request);
        changeOtp.consume(custId);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @PreAuthorize("hasAnyRole('BANK_OFFICER','ADMIN')")
    @PutMapping("/{id}")
    public CustomerProofOfIdDto update(@PathVariable String custId, @PathVariable Long id, @Valid @RequestBody CustomerProofOfIdRequest request,
                                       @RequestHeader(value = ProfileChangeOtpService.TOKEN_HEADER, required = false) String changeToken) {
        changeOtp.require(custId, changeToken, null);
        CustomerProofOfIdDto saved = service.update(custId, id, request);
        changeOtp.consume(custId);
        return saved;
    }

    @PreAuthorize("hasAnyRole('BANK_OFFICER','ADMIN')")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String custId, @PathVariable Long id,
                                       @RequestHeader(value = ProfileChangeOtpService.TOKEN_HEADER, required = false) String changeToken) {
        changeOtp.require(custId, changeToken, null);
        service.delete(custId, id);
        changeOtp.consume(custId);
        return ResponseEntity.noContent().build();
    }
}

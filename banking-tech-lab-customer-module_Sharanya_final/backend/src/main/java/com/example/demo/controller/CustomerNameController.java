package com.example.demo.controller;

import com.example.demo.dto.CustomerNameDto;
import com.example.demo.dto.CustomerNameRequest;
import com.example.demo.service.CustomerNameService;
import com.example.demo.service.ProfileChangeOtpService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * /api/customer/{custId}/names. Role rules per the swagger contract; row-level ownership is enforced in the service.
 * Changes need a verified change OTP (X-Change-Token); onboarding saves names through the service, without one.
 */
@RestController
@RequestMapping("/api/customer/{custId}/names")
public class CustomerNameController {

    private final CustomerNameService service;
    private final ProfileChangeOtpService changeOtp;

    public CustomerNameController(CustomerNameService service, ProfileChangeOtpService changeOtp) {
        this.service = service;
        this.changeOtp = changeOtp;
    }

    @PreAuthorize("hasAnyRole('CUSTOMER','BANK_OFFICER','ADMIN')")
    @GetMapping
    public List<CustomerNameDto> list(@PathVariable String custId, @RequestParam(defaultValue = "false") boolean unmask) {
        return service.list(custId, unmask);
    }

    @PreAuthorize("hasAnyRole('BANK_OFFICER','ADMIN')")
    @PostMapping
    public ResponseEntity<CustomerNameDto> add(@PathVariable String custId, @Valid @RequestBody CustomerNameRequest request,
                                               @RequestHeader(value = ProfileChangeOtpService.TOKEN_HEADER, required = false) String changeToken) {
        changeOtp.require(custId, changeToken, null);
        CustomerNameDto saved = service.add(custId, request);
        changeOtp.consume(custId);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @PreAuthorize("hasAnyRole('BANK_OFFICER','ADMIN')")
    @PutMapping("/{id}")
    public CustomerNameDto update(@PathVariable String custId, @PathVariable Long id, @Valid @RequestBody CustomerNameRequest request,
                                  @RequestHeader(value = ProfileChangeOtpService.TOKEN_HEADER, required = false) String changeToken) {
        changeOtp.require(custId, changeToken, null);
        CustomerNameDto saved = service.update(custId, id, request);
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

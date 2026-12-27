package com.example.demo.controller;

import com.example.demo.dto.CustomerAddressDto;
import com.example.demo.dto.CustomerAddressRequest;
import com.example.demo.service.CustomerAddressService;
import com.example.demo.service.ProfileChangeOtpService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * /api/customer/{custId}/addresses. Role rules per the swagger contract; row-level ownership is enforced in the service.
 * Changes need a verified change OTP (X-Change-Token); onboarding saves addresses through the service, without one.
 */
@RestController
@RequestMapping("/api/customer/{custId}/addresses")
public class CustomerAddressController {

    private final CustomerAddressService service;
    private final ProfileChangeOtpService changeOtp;

    public CustomerAddressController(CustomerAddressService service, ProfileChangeOtpService changeOtp) {
        this.service = service;
        this.changeOtp = changeOtp;
    }

    @PreAuthorize("hasAnyRole('CUSTOMER','BANK_OFFICER','ADMIN')")
    @GetMapping
    public List<CustomerAddressDto> list(@PathVariable String custId, @RequestParam(defaultValue = "false") boolean unmask) {
        return service.list(custId, unmask);
    }

    @PreAuthorize("hasAnyRole('CUSTOMER','BANK_OFFICER','ADMIN')")
    @PostMapping
    public ResponseEntity<CustomerAddressDto> add(@PathVariable String custId, @Valid @RequestBody CustomerAddressRequest request,
                                                  @RequestHeader(value = ProfileChangeOtpService.TOKEN_HEADER, required = false) String changeToken) {
        changeOtp.require(custId, changeToken, null);
        CustomerAddressDto saved = service.add(custId, request);
        changeOtp.consume(custId);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @PreAuthorize("hasAnyRole('CUSTOMER','BANK_OFFICER','ADMIN')")
    @PutMapping("/{id}")
    public CustomerAddressDto update(@PathVariable String custId, @PathVariable Long id, @Valid @RequestBody CustomerAddressRequest request,
                                     @RequestHeader(value = ProfileChangeOtpService.TOKEN_HEADER, required = false) String changeToken) {
        changeOtp.require(custId, changeToken, null);
        CustomerAddressDto saved = service.update(custId, id, request);
        changeOtp.consume(custId);
        return saved;
    }

    @PreAuthorize("hasAnyRole('CUSTOMER','BANK_OFFICER','ADMIN')")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String custId, @PathVariable Long id,
                                       @RequestHeader(value = ProfileChangeOtpService.TOKEN_HEADER, required = false) String changeToken) {
        changeOtp.require(custId, changeToken, null);
        service.delete(custId, id);
        changeOtp.consume(custId);
        return ResponseEntity.noContent().build();
    }
}

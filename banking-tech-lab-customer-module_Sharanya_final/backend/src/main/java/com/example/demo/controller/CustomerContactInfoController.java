package com.example.demo.controller;

import com.example.demo.dto.CustomerContactDto;
import com.example.demo.dto.CustomerContactRequest;
import com.example.demo.service.CustomerContactInfoService;
import com.example.demo.service.ProfileChangeOtpService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * /api/customer/{custId}/contacts. Role rules per the swagger contract; row-level ownership is enforced in the service.
 * Changes need a verified change OTP (X-Change-Token): one sent to the new address when the change sets an EMAIL,
 * otherwise one sent to the registered email. Onboarding saves contacts through the service, without one.
 */
@RestController
@RequestMapping("/api/customer/{custId}/contacts")
public class CustomerContactInfoController {

    private final CustomerContactInfoService service;
    private final ProfileChangeOtpService changeOtp;

    public CustomerContactInfoController(CustomerContactInfoService service, ProfileChangeOtpService changeOtp) {
        this.service = service;
        this.changeOtp = changeOtp;
    }

    @PreAuthorize("hasAnyRole('CUSTOMER','BANK_OFFICER','ADMIN')")
    @GetMapping
    public List<CustomerContactDto> list(@PathVariable String custId, @RequestParam(defaultValue = "false") boolean unmask) {
        return service.list(custId, unmask);
    }

    @PreAuthorize("hasAnyRole('CUSTOMER','BANK_OFFICER','ADMIN')")
    @PostMapping
    public ResponseEntity<CustomerContactDto> add(@PathVariable String custId, @Valid @RequestBody CustomerContactRequest request,
                                                  @RequestHeader(value = ProfileChangeOtpService.TOKEN_HEADER, required = false) String changeToken) {
        changeOtp.require(custId, changeToken, newEmailIn(request));
        CustomerContactDto saved = service.add(custId, request);
        changeOtp.consume(custId);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @PreAuthorize("hasAnyRole('CUSTOMER','BANK_OFFICER','ADMIN')")
    @PutMapping("/{id}")
    public CustomerContactDto update(@PathVariable String custId, @PathVariable Long id, @Valid @RequestBody CustomerContactRequest request,
                                     @RequestHeader(value = ProfileChangeOtpService.TOKEN_HEADER, required = false) String changeToken) {
        changeOtp.require(custId, changeToken, newEmailIn(request));
        CustomerContactDto saved = service.update(custId, id, request);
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

    /** The address being set when the request is an EMAIL contact, otherwise null. */
    private String newEmailIn(CustomerContactRequest request) {
        boolean email = "EMAIL".equals(service.classificationFor(request.getClassificationId()).getCstclTypValue());
        return email ? request.getValue() : null;
    }
}

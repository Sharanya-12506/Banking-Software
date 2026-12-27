package com.example.demo.controller;

import com.example.demo.dto.ChangeOtpRequest;
import com.example.demo.dto.ChangeOtpResponse;
import com.example.demo.service.ProfileChangeOtpService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** /api/customer/{custId}/change-otp: the OTP that confirms a change to a customer's details. */
@RestController
@RequestMapping("/api/customer/{custId}/change-otp")
public class ChangeOtpController {

    private final ProfileChangeOtpService service;

    public ChangeOtpController(ProfileChangeOtpService service) {
        this.service = service;
    }

    /** Sends a code to the registered email, or to {@code newEmail} when the change sets a new email address. */
    @PreAuthorize("hasAnyRole('CUSTOMER','BANK_OFFICER','ADMIN')")
    @PostMapping
    public ChangeOtpResponse send(@PathVariable String custId, @Valid @RequestBody(required = false) ChangeOtpRequest request) {
        return service.send(custId, request == null ? null : request.getNewEmail());
    }

    /** Checks the code; the returned changeToken goes in the X-Change-Token header of the change request. */
    @PreAuthorize("hasAnyRole('CUSTOMER','BANK_OFFICER','ADMIN')")
    @PostMapping("/verify")
    public ChangeOtpResponse verify(@PathVariable String custId, @Valid @RequestBody ChangeOtpRequest request) {
        return service.verify(custId, request.getCode());
    }
}

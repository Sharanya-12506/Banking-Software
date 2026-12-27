package com.example.demo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * Claims a customer profile that a bank officer created before the customer had a login.
 * The customer must prove they are that person: customer id + date of birth + one value the bank already holds
 * for them (mobile number, email or ID-document number).
 */
public class LinkCustomerRequest {

    @NotBlank(message = "custId is required")
    @Size(max = 32)
    private String custId;

    @NotNull(message = "dateOfBirth is required")
    @Past(message = "dateOfBirth must be in the past")
    private LocalDate dateOfBirth;

    @NotBlank(message = "verification is required")
    @Size(max = 255)
    private String verification;

    public LinkCustomerRequest() {
    }

    public String getCustId() { return custId; }
    public void setCustId(String v) { this.custId = v; }
    public LocalDate getDateOfBirth() { return dateOfBirth; }
    public void setDateOfBirth(LocalDate v) { this.dateOfBirth = v; }
    public String getVerification() { return verification; }
    public void setVerification(String v) { this.verification = v; }
}

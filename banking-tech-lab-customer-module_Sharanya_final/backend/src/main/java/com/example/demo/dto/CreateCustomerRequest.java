package com.example.demo.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.List;

/**
 * Officer / admin onboarding of a walk-in customer. The KYC records are collected in the same request; the customer
 * is created PENDING and only becomes ACTIVE once an officer has verified the KYC.
 */
public class CreateCustomerRequest {

    private Long userId;

    @NotBlank(message = "custType is required")
    @Size(max = 30)
    private String custType;

    @NotBlank(message = "fullName is required")
    @Size(max = 255)
    private String fullName;

    @NotNull(message = "Date of birth is required")
    @Past(message = "dateOfBirth must be in the past")
    private LocalDate dateOfBirth;

    @NotBlank(message = "Gender is required")
    @Pattern(regexp = "(?i)MALE|FEMALE|OTHER", message = "Gender must be MALE, FEMALE or OTHER")
    private String gender;

    private String preferredLanguage;

    private String countryOfOrigin;

    private String custCategoryCode;

    private LocalDate effectiveDate;

    @Valid
    private List<CustomerNameRequest> names;

    @Valid
    @NotEmpty(message = "at least one address is required for KYC")
    private List<CustomerAddressRequest> addresses;

    @Valid
    @NotEmpty(message = "the customer's mobile number and email address are required for KYC")
    private List<CustomerContactRequest> contacts;

    @Valid
    @NotEmpty(message = "at least one proof of ID is required for KYC")
    private List<CustomerProofOfIdRequest> proofOfIds;

    public CreateCustomerRequest() {
    }

    public Long getUserId() { return userId; }
    public void setUserId(Long v) { this.userId = v; }

    public String getCustType() { return custType; }
    public void setCustType(String v) { this.custType = v; }

    public String getFullName() { return fullName; }
    public void setFullName(String v) { this.fullName = v; }

    public LocalDate getDateOfBirth() { return dateOfBirth; }
    public void setDateOfBirth(LocalDate v) { this.dateOfBirth = v; }

    public String getGender() { return gender; }
    public void setGender(String v) { this.gender = v; }

    public String getPreferredLanguage() { return preferredLanguage; }
    public void setPreferredLanguage(String v) { this.preferredLanguage = v; }

    public String getCountryOfOrigin() { return countryOfOrigin; }
    public void setCountryOfOrigin(String v) { this.countryOfOrigin = v; }

    public String getCustCategoryCode() { return custCategoryCode; }
    public void setCustCategoryCode(String v) { this.custCategoryCode = v; }

    public LocalDate getEffectiveDate() { return effectiveDate; }
    public void setEffectiveDate(LocalDate v) { this.effectiveDate = v; }

    public List<CustomerNameRequest> getNames() { return names; }
    public void setNames(List<CustomerNameRequest> v) { this.names = v; }

    public List<CustomerAddressRequest> getAddresses() { return addresses; }
    public void setAddresses(List<CustomerAddressRequest> v) { this.addresses = v; }

    public List<CustomerContactRequest> getContacts() { return contacts; }
    public void setContacts(List<CustomerContactRequest> v) { this.contacts = v; }

    public List<CustomerProofOfIdRequest> getProofOfIds() { return proofOfIds; }
    public void setProofOfIds(List<CustomerProofOfIdRequest> v) { this.proofOfIds = v; }

}

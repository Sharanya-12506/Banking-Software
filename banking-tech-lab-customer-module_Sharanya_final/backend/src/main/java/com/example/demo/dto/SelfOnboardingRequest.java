package com.example.demo.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.List;

/** Customer self-onboarding: the customer submits their own profile + KYC documents in one call; it is created PENDING until an officer verifies it. */
public class SelfOnboardingRequest {

    @NotBlank(message = "fullName is required")
    @Size(max = 255)
    private String fullName;

    @NotNull(message = "dateOfBirth is required")
    @Past(message = "dateOfBirth must be in the past")
    private LocalDate dateOfBirth;

    @NotBlank(message = "gender is required")
    private String gender;

    private String preferredLanguage;

    private String countryOfOrigin;

    @Valid
    private List<CustomerNameRequest> names;

    @Valid
    @NotEmpty(message = "at least one address is required")
    private List<CustomerAddressRequest> addresses;

    @Valid
    @NotEmpty(message = "at least one contact is required")
    private List<CustomerContactRequest> contacts;

    @Valid
    @NotEmpty(message = "at least one proof of ID is required for KYC")
    private List<CustomerProofOfIdRequest> proofOfIds;

    public SelfOnboardingRequest() {
    }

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

    public List<CustomerNameRequest> getNames() { return names; }
    public void setNames(List<CustomerNameRequest> v) { this.names = v; }

    public List<CustomerAddressRequest> getAddresses() { return addresses; }
    public void setAddresses(List<CustomerAddressRequest> v) { this.addresses = v; }

    public List<CustomerContactRequest> getContacts() { return contacts; }
    public void setContacts(List<CustomerContactRequest> v) { this.contacts = v; }

    public List<CustomerProofOfIdRequest> getProofOfIds() { return proofOfIds; }
    public void setProofOfIds(List<CustomerProofOfIdRequest> v) { this.proofOfIds = v; }

}

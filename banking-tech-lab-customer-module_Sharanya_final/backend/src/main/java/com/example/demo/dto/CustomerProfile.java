package com.example.demo.dto;

import java.time.LocalDate;
import java.util.List;

/** Customer core details plus (for single-customer reads) all current typed child records; child lists are null in search results. */
public class CustomerProfile {

    private String custId;

    private String custType;

    private String fullName;

    private LocalDate dateOfBirth;

    private String gender;

    private String preferredLanguage;

    private String status;

    private String countryOfOrigin;

    /** ISO 4217 currency the customer's accounts are held in, from their country of origin. */
    private String currencyCode;

    private String custCategoryCode;

    private LocalDate effectiveDate;

    /** True once a customer login is attached to this profile (staff use this to see whether the customer registered online). */
    private Boolean loginLinked;

    private List<CustomerNameDto> names;

    private List<CustomerAddressDto> addresses;

    private List<CustomerContactDto> contacts;

    private List<CustomerProofOfIdDto> proofOfIds;

    private List<CustomerIdentificationDto> identifications;

    public CustomerProfile() {
    }

    public Boolean getLoginLinked() { return loginLinked; }
    public void setLoginLinked(Boolean v) { this.loginLinked = v; }

    public String getCustId() { return custId; }
    public void setCustId(String v) { this.custId = v; }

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

    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }

    public String getCountryOfOrigin() { return countryOfOrigin; }
    public void setCountryOfOrigin(String v) { this.countryOfOrigin = v; }

    public String getCurrencyCode() { return currencyCode; }
    public void setCurrencyCode(String v) { this.currencyCode = v; }

    public String getCustCategoryCode() { return custCategoryCode; }
    public void setCustCategoryCode(String v) { this.custCategoryCode = v; }

    public LocalDate getEffectiveDate() { return effectiveDate; }
    public void setEffectiveDate(LocalDate v) { this.effectiveDate = v; }

    public List<CustomerNameDto> getNames() { return names; }
    public void setNames(List<CustomerNameDto> v) { this.names = v; }

    public List<CustomerAddressDto> getAddresses() { return addresses; }
    public void setAddresses(List<CustomerAddressDto> v) { this.addresses = v; }

    public List<CustomerContactDto> getContacts() { return contacts; }
    public void setContacts(List<CustomerContactDto> v) { this.contacts = v; }

    public List<CustomerProofOfIdDto> getProofOfIds() { return proofOfIds; }
    public void setProofOfIds(List<CustomerProofOfIdDto> v) { this.proofOfIds = v; }

    public List<CustomerIdentificationDto> getIdentifications() { return identifications; }
    public void setIdentifications(List<CustomerIdentificationDto> v) { this.identifications = v; }


    /** Why the customer was suspended or closed (staff views). */
    private String statusReason;
    public String getStatusReason() { return statusReason; }
    public void setStatusReason(String statusReason) { this.statusReason = statusReason; }
}

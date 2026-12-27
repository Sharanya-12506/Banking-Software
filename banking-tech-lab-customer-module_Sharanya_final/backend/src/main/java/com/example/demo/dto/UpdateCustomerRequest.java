package com.example.demo.dto;

import jakarta.validation.constraints.*;
import java.time.LocalDate;

public class UpdateCustomerRequest {

    @Size(max = 255)
    private String fullName;

    private String status;

    private String preferredLanguage;

    private String countryOfOrigin;

    private String custCategoryCode;

    private LocalDate effectiveDate;

    public UpdateCustomerRequest() {
    }

    public String getFullName() { return fullName; }
    public void setFullName(String v) { this.fullName = v; }

    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }

    public String getPreferredLanguage() { return preferredLanguage; }
    public void setPreferredLanguage(String v) { this.preferredLanguage = v; }

    public String getCountryOfOrigin() { return countryOfOrigin; }
    public void setCountryOfOrigin(String v) { this.countryOfOrigin = v; }

    public String getCustCategoryCode() { return custCategoryCode; }
    public void setCustCategoryCode(String v) { this.custCategoryCode = v; }

    public LocalDate getEffectiveDate() { return effectiveDate; }
    public void setEffectiveDate(LocalDate v) { this.effectiveDate = v; }


    /** Legacy optional field retained for API compatibility; status changes do not require it. */
    private String statusReason;
    public String getStatusReason() { return statusReason; }
    public void setStatusReason(String statusReason) { this.statusReason = statusReason; }
}

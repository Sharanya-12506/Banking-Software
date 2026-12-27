package com.example.demo.dto;

import jakarta.validation.constraints.*;
import java.time.LocalDate;

public class CustomerAddressRequest {

    @NotNull(message = "classificationId is required")
    private Long classificationId;

    @NotBlank(message = "value is required")
    @Size(max = 255)
    private String value;

    private LocalDate effectiveDate;

    public CustomerAddressRequest() {
    }

    public Long getClassificationId() { return classificationId; }
    public void setClassificationId(Long v) { this.classificationId = v; }

    public String getValue() { return value; }
    public void setValue(String v) { this.value = v; }

    public LocalDate getEffectiveDate() { return effectiveDate; }
    public void setEffectiveDate(LocalDate v) { this.effectiveDate = v; }

}

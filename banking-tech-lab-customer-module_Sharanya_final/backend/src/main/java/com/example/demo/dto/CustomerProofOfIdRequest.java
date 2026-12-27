package com.example.demo.dto;

import jakarta.validation.constraints.*;
import java.time.LocalDate;

public class CustomerProofOfIdRequest {

    @NotNull(message = "classificationId is required")
    private Long classificationId;

    @NotBlank(message = "value is required")
    @Size(max = 255)
    private String value;

    @NotNull(message = "startDate is required")
    private LocalDate startDate;

    private LocalDate endDate;

    @NotNull(message = "effectiveDate is required")
    private LocalDate effectiveDate;

    public CustomerProofOfIdRequest() {
    }

    public Long getClassificationId() { return classificationId; }
    public void setClassificationId(Long v) { this.classificationId = v; }

    public String getValue() { return value; }
    public void setValue(String v) { this.value = v; }

    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate v) { this.startDate = v; }

    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate v) { this.endDate = v; }

    public LocalDate getEffectiveDate() { return effectiveDate; }
    public void setEffectiveDate(LocalDate v) { this.effectiveDate = v; }

}

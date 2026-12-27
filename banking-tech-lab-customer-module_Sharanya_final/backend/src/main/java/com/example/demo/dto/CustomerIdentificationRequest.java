package com.example.demo.dto;

import jakarta.validation.constraints.*;
import java.time.LocalDate;

public class CustomerIdentificationRequest {

    @NotNull(message = "classificationId is required")
    private Long classificationId;

    @NotBlank(message = "idItem is required")
    @Size(max = 255)
    private String idItem;

    private LocalDate effectiveDate;

    public CustomerIdentificationRequest() {
    }

    public Long getClassificationId() { return classificationId; }
    public void setClassificationId(Long v) { this.classificationId = v; }

    public String getIdItem() { return idItem; }
    public void setIdItem(String v) { this.idItem = v; }

    public LocalDate getEffectiveDate() { return effectiveDate; }
    public void setEffectiveDate(LocalDate v) { this.effectiveDate = v; }

}

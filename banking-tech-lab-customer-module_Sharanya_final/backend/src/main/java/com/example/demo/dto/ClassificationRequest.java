package com.example.demo.dto;

import jakarta.validation.constraints.*;
import java.time.LocalDate;

public class ClassificationRequest {

    @NotBlank(message = "type is required")
    @Size(max = 50)
    private String type;

    @NotBlank(message = "value is required")
    @Size(max = 100)
    private String value;

    private LocalDate effectiveDate;

    public ClassificationRequest() {
    }

    public String getType() { return type; }
    public void setType(String v) { this.type = v; }

    public String getValue() { return value; }
    public void setValue(String v) { this.value = v; }

    public LocalDate getEffectiveDate() { return effectiveDate; }
    public void setEffectiveDate(LocalDate v) { this.effectiveDate = v; }

}

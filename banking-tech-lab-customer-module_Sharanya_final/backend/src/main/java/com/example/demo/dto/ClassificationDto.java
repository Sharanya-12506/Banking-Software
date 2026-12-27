package com.example.demo.dto;

import java.time.LocalDate;

public class ClassificationDto {

    private Long id;

    private String type;

    private String value;

    private LocalDate effectiveDate;

    public ClassificationDto() {
    }

    public Long getId() { return id; }
    public void setId(Long v) { this.id = v; }

    public String getType() { return type; }
    public void setType(String v) { this.type = v; }

    public String getValue() { return value; }
    public void setValue(String v) { this.value = v; }

    public LocalDate getEffectiveDate() { return effectiveDate; }
    public void setEffectiveDate(LocalDate v) { this.effectiveDate = v; }

}

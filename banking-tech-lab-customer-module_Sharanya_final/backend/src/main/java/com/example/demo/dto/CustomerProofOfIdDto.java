package com.example.demo.dto;

import java.time.LocalDate;

public class CustomerProofOfIdDto {

    private Long id;

    private String custId;

    private Long classificationId;

    private String classificationType;

    private String classificationValue;

    private String value;

    private LocalDate startDate;

    private LocalDate endDate;

    private LocalDate effectiveDate;

    public CustomerProofOfIdDto() {
    }

    public Long getId() { return id; }
    public void setId(Long v) { this.id = v; }

    public String getCustId() { return custId; }
    public void setCustId(String v) { this.custId = v; }

    public Long getClassificationId() { return classificationId; }
    public void setClassificationId(Long v) { this.classificationId = v; }

    public String getClassificationType() { return classificationType; }
    public void setClassificationType(String v) { this.classificationType = v; }

    public String getClassificationValue() { return classificationValue; }
    public void setClassificationValue(String v) { this.classificationValue = v; }

    public String getValue() { return value; }
    public void setValue(String v) { this.value = v; }

    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate v) { this.startDate = v; }

    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate v) { this.endDate = v; }

    public LocalDate getEffectiveDate() { return effectiveDate; }
    public void setEffectiveDate(LocalDate v) { this.effectiveDate = v; }

}

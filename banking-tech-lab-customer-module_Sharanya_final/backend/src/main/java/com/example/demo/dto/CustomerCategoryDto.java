package com.example.demo.dto;

import java.math.BigDecimal;

public class CustomerCategoryDto {

    private String code;

    private String name;

    private BigDecimal rateAdjustment;

    public CustomerCategoryDto() {
    }

    public String getCode() { return code; }
    public void setCode(String v) { this.code = v; }

    public String getName() { return name; }
    public void setName(String v) { this.name = v; }

    public BigDecimal getRateAdjustment() { return rateAdjustment; }
    public void setRateAdjustment(BigDecimal v) { this.rateAdjustment = v; }

}

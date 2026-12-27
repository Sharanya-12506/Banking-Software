package com.example.demo.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;

/**
 * CUSTOMER_CATEGORY lookup (ER: "NEW (lookup)", shown in the Banking/FD module
 * group). The Customer module only references it through CUST_CATEGORY_CODE;
 * the Product &amp; Pricing group owns the rate-adjustment semantics.
 */
@Entity
@Table(name = "CUSTOMER_CATEGORY")
public class CustomerCategory {

    @Id
    @Column(name = "CUST_CATEGORY_CODE", length = 20)
    private String custCategoryCode;

    @Column(name = "CUST_CATEGORY_NAME", length = 100, nullable = false)
    private String custCategoryName;

    @Column(name = "CUST_CATEGORY_RATE_ADJ", precision = 6, scale = 4, nullable = false)
    private BigDecimal custCategoryRateAdj;

    public CustomerCategory() {
    }

    public CustomerCategory(String code, String name, BigDecimal rateAdj) {
        this.custCategoryCode = code;
        this.custCategoryName = name;
        this.custCategoryRateAdj = rateAdj;
    }

    public String getCustCategoryCode() { return custCategoryCode; }
    public void setCustCategoryCode(String v) { this.custCategoryCode = v; }
    public String getCustCategoryName() { return custCategoryName; }
    public void setCustCategoryName(String v) { this.custCategoryName = v; }
    public BigDecimal getCustCategoryRateAdj() { return custCategoryRateAdj; }
    public void setCustCategoryRateAdj(BigDecimal v) { this.custCategoryRateAdj = v; }
}

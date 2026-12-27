package com.bank.product.model;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.*;
import com.bank.product.time.BusinessTime;

@Entity @Table(name="PRD_MSTR") @Getter @Setter @NoArgsConstructor
public class Product extends AuditableEntity {
    @Id @Column(name="PRDMS_PRODUCT_CODE",length=20) private String productCode;
    @Column(name="PRDMS_PRODUCT_ID",nullable=false,unique=true,length=20) private String productId;
    @Column(name="PRDMS_PRODUCT_NAME",nullable=false,length=100) private String productName;
    @Column(name="PRDMS_MARKET_NAME",nullable=false,length=100) private String marketName;
    @Column(name="PRDMS_PRODUCT_LINE",nullable=false,length=30) private String productLine;
    @Column(name="PRDMS_PRODUCT_TYPE",nullable=false,length=30) private String productType;
    @Column(name="PRDMS_PRODUCT_SUBTYPE",length=30) private String productSubtype;
    @Column(name="PRDMS_PRODUCT_GROUP",length=30) private String productGroup;
    @Column(name="PRDMS_CURRENCY",nullable=false,length=3) private String currency;
    @Column(name="PRDMS_MIN_AMOUNT",precision=15,scale=2) private BigDecimal minAmount;
    @Column(name="PRDMS_MAX_AMOUNT",precision=15,scale=2) private BigDecimal maxAmount;
    @Column(name="PRDMS_MIN_AGE") private Integer minAge;
    @Column(name="PRDMS_DEFAULT_COMPOUNDING_FREQUENCY",length=20) private String defaultCompoundingFrequency;
    @Column(name="PRDMS_DEFAULT_PAYOUT_FREQUENCY",length=20) private String defaultPayoutFrequency;
    @Column(name="PRDMS_SUPPORTED_FREQUENCIES",length=200) private String supportedFrequencies;
    @Column(name="PRDMS_DEFAULT_MATURITY_INSTRUCTION",length=30) private String defaultMaturityInstruction;
    @Column(name="PRDMS_TDS_RATE",precision=9,scale=6) private BigDecimal tdsRate;
    @Column(name="PRDMS_TDS_EXEMPTION_THRESHOLD",precision=15,scale=2) private BigDecimal tdsExemptionThreshold;
    @Column(name="PRDMS_MIN_TERM_MONTHS",nullable=false) private Integer minTermMonths;
    @Column(name="PRDMS_MAX_TERM_MONTHS",nullable=false) private Integer maxTermMonths;
    @Column(name="PRDMS_MIN_RATE",precision=9,scale=6) private BigDecimal minRate;
    @Column(name="PRDMS_MAX_RATE",precision=9,scale=6) private BigDecimal maxRate;
    @Column(name="PRDMS_EFFECTIVE_DATE",nullable=false) private LocalDate effectiveDate;
    @Column(name="PRDMS_EXPIRY_DATE") private LocalDate expiryDate;
    @Enumerated(EnumType.STRING) @Column(name="PRDMS_STATUS",nullable=false,length=30) private ProductStatus status;
    @Column(name="PRDMS_APPROVAL_STATUS",nullable=false,length=20) private String approvalStatus;
    @Column(name="PRDMS_CREATED_AT",nullable=false,updatable=false) private OffsetDateTime createdAt;
    @Column(name="PRDMS_UPDATED_AT",nullable=false) private OffsetDateTime updatedAt;
    @OneToMany(mappedBy="product",cascade=CascadeType.ALL,orphanRemoval=true) private List<ProductRole> roles=new ArrayList<>();
    @OneToMany(mappedBy="product",cascade=CascadeType.ALL,orphanRemoval=true) private List<ProductBalanceType> balanceTypes=new ArrayList<>();
    @OneToMany(mappedBy="product",cascade=CascadeType.ALL,orphanRemoval=true) private List<ProductTransactionType> transactionTypes=new ArrayList<>();
    @OneToMany(mappedBy="product",cascade=CascadeType.ALL,orphanRemoval=true) private List<ProductFeeRate> feeRates=new ArrayList<>();
    @OneToMany(mappedBy="product",cascade=CascadeType.ALL,orphanRemoval=true) private List<ProductTermRule> termRules=new ArrayList<>();
    @OneToMany(mappedBy="product",cascade=CascadeType.ALL,orphanRemoval=true) private List<ProductBusinessRule> businessRules=new ArrayList<>();
    @OneToMany(mappedBy="product",cascade=CascadeType.ALL,orphanRemoval=true) private List<CustomerCommunication> communications=new ArrayList<>();
    @PrePersist void timestamps(){createdAt=BusinessTime.offsetNow();updatedAt=createdAt;} @PreUpdate void updated(){updatedAt=BusinessTime.offsetNow();}
}

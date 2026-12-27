package com.bank.product.model;
import jakarta.persistence.*; import lombok.*; import java.math.BigDecimal; import java.time.LocalDate;
@Entity @Table(name="PRD_FEE") @Getter @Setter @NoArgsConstructor public class ProductFeeRate extends AuditableEntity {
 @Id @Column(name="PRDFE_FEE_RATE_ID",length=20) private String feeRateId; @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="PRDFE_PRODUCT_CODE",nullable=false) private Product product;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="PRDFE_CATEGORY_CODE") private CustomerCategory category;
 @Column(name="PRDFE_FEE_TYPE",nullable=false,length=30) private String feeType; @Column(name="PRDFE_FEE_NAME",nullable=false,length=50) private String feeName;
 @Column(name="PRDFE_FEE_AMOUNT",precision=15,scale=2) private BigDecimal feeAmount; @Column(name="PRDFE_FEE_PERCENT",precision=9,scale=6) private BigDecimal feePercent;
 @Column(name="PRDFE_TRIGGER_EVENT",length=50) private String triggerEvent; @Column(name="PRDFE_ADDITIONAL_RATE_PERCENT",precision=9,scale=6) private BigDecimal additionalRatePercent;
 @Column(name="PRDFE_PENALTY_PERCENT",precision=9,scale=6) private BigDecimal penaltyPercent; @Column(name="PRDFE_EFFECTIVE_DATE",nullable=false) private LocalDate effectiveDate; @Column(name="PRDFE_EXPIRY_DATE") private LocalDate expiryDate;
}

package com.bank.product.model;
import jakarta.persistence.*; import lombok.*;
@Entity @Table(name="PRD_TERM") @Getter @Setter @NoArgsConstructor public class ProductTermRule extends AuditableEntity {
 @Id @Column(name="PRDTM_TERM_RULE_ID",length=20) private String termRuleId; @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="PRDTM_PRODUCT_CODE",nullable=false) private Product product;
 @Column(name="PRDTM_DURATION_UNIT",nullable=false,length=10) private String durationUnit; @Column(name="PRDTM_MIN_VALUE",nullable=false) private Integer minValue;
 @Column(name="PRDTM_MAX_VALUE",nullable=false) private Integer maxValue; @Column(name="PRDTM_DEFAULT_VALUE",nullable=false) private Integer defaultValue;
}

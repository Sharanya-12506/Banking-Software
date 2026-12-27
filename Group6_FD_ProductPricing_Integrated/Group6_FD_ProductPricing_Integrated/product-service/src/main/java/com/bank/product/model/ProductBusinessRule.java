package com.bank.product.model;
import jakarta.persistence.*; import lombok.*;
@Entity @Table(name="PRD_BUSRL") @Getter @Setter @NoArgsConstructor public class ProductBusinessRule extends AuditableEntity {
 @Id @Column(name="PRDBR_RULE_ID",length=20) private String ruleId; @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="PRDBR_PRODUCT_CODE",nullable=false) private Product product;
 @Column(name="PRDBR_RULE_CODE",nullable=false,length=40) private String ruleCode; @Column(name="PRDBR_RULE_VALUE",nullable=false,length=200) private String ruleValue;
 @Column(name="PRDBR_ENABLED",nullable=false) private boolean enabled; @Column(name="PRDBR_DESCRIPTION",length=200) private String description;
}

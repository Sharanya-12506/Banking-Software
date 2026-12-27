package com.bank.product.model;
import jakarta.persistence.*; import lombok.*;
@Entity @Table(name="PRD_ROLE") @Getter @Setter @NoArgsConstructor public class ProductRole extends AuditableEntity {
 @Id @Column(name="PRDRL_ROLE_ID",length=20) private String roleId; @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="PRDRL_PRODUCT_CODE",nullable=false) private Product product;
 @Column(name="PRDRL_ROLE_TYPE",nullable=false,length=30) private String roleType; @Column(name="PRDRL_IS_MANDATORY",nullable=false) private boolean mandatory;
}

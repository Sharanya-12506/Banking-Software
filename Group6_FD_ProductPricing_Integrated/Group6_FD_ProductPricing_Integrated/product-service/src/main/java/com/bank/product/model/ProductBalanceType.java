package com.bank.product.model;
import jakarta.persistence.*; import lombok.*;
@Entity @Table(name="PRD_BALTY") @Getter @Setter @NoArgsConstructor public class ProductBalanceType extends AuditableEntity {
 @Id @Column(name="PRDBL_BALANCE_TYPE_ID",length=20) private String balanceTypeId; @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="PRDBL_PRODUCT_CODE",nullable=false) private Product product;
 @Column(name="PRDBL_BALANCE_CODE",nullable=false,length=20) private String balanceCode; @Column(name="PRDBL_CLASSIFICATION",nullable=false,length=30) private String classification;
}

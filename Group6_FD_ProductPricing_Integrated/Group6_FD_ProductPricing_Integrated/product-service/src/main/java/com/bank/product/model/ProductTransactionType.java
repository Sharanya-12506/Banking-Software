package com.bank.product.model;
import jakarta.persistence.*; import lombok.*;
@Entity @Table(name="PRD_TXNTY") @Getter @Setter @NoArgsConstructor public class ProductTransactionType extends AuditableEntity {
 @Id @Column(name="PRDTX_TXN_TYPE_ID",length=20) private String transactionTypeId; @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="PRDTX_PRODUCT_CODE",nullable=false) private Product product;
 @Column(name="PRDTX_TXN_CODE",nullable=false,length=20) private String transactionCode; @Column(name="PRDTX_TXN_NAME",nullable=false,length=50) private String transactionName;
 @Column(name="PRDTX_DC_INDICATOR",nullable=false,length=1,columnDefinition="CHAR(1)") private String debitCreditIndicator;
}

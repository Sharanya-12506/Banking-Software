package com.bank.product.model;
import jakarta.persistence.*; import lombok.*;
@Entity @Table(name="PRD_COMM") @Getter @Setter @NoArgsConstructor public class CustomerCommunication extends AuditableEntity {
 @Id @Column(name="PRDCM_COMMUNICATION_ID",length=20) private String communicationId; @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="PRDCM_PRODUCT_CODE",nullable=false) private Product product;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="PRDCM_CATEGORY_CODE",nullable=false) private CustomerCategory category;
 @Column(name="PRDCM_COMMUNICATION_TYPE",nullable=false,length=30) private String communicationType; @Column(name="PRDCM_CHANNEL",nullable=false,length=20) private String channel;
 @Column(name="PRDCM_FREQUENCY",nullable=false,length=20) private String frequency; @Column(name="PRDCM_TEMPLATE_NAME",nullable=false,length=50) private String templateName; @Column(name="PRDCM_IS_ACTIVE",nullable=false) private boolean active;
}

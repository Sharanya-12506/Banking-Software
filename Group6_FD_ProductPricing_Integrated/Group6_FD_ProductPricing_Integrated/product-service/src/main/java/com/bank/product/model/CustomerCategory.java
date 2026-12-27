package com.bank.product.model;
import com.fasterxml.jackson.annotation.JsonIgnore; import jakarta.persistence.*; import lombok.*; import java.util.*;
@Entity @Table(name="CUST_CL") @Getter @Setter @NoArgsConstructor public class CustomerCategory extends AuditableEntity {
 @Id @Column(name="CSTCL_CATEGORY_CODE",length=20) private String categoryCode; @Column(name="CSTCL_CATEGORY_NAME",nullable=false,length=50) private String categoryName;
 @Column(name="CSTCL_DESCRIPTION",length=200) private String description; @JsonIgnore @OneToMany(mappedBy="category") private List<ProductFeeRate> feeRates=new ArrayList<>();
}

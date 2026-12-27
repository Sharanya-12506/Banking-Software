package com.bank.product.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "PRD_CCY")
@Getter @Setter @NoArgsConstructor
public class Currency extends AuditableEntity {
    @Id @Column(name = "PRDCY_CURRENCY_CODE", length = 3) private String currencyCode;
    @Column(name = "PRDCY_CURRENCY_NAME", nullable = false, length = 50) private String currencyName;
    @Column(name = "PRDCY_CURRENCY_SYMBOL", length = 5) private String currencySymbol;
    @Column(name = "PRDCY_DECIMAL_PLACES", nullable = false) private Integer decimalPlaces;
    @Column(name = "PRDCY_IS_ACTIVE", nullable = false) private boolean active;
}

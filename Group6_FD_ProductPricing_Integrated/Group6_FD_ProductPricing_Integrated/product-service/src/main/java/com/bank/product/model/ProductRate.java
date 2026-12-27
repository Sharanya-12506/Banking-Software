package com.bank.product.model;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "PRD_RATE")
@Getter @Setter @NoArgsConstructor
public class ProductRate extends AuditableEntity {
    @Id @Column(name = "PRDRT_RATE_ID", length = 20) private String rateId;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "PRDRT_PRODUCT_CODE", nullable = false) private Product product;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "PRDRT_CATEGORY_CODE") private CustomerCategory category;
    @Column(name = "PRDRT_MIN_TENURE_MONTHS") private Integer minTenureMonths;
    @Column(name = "PRDRT_MAX_TENURE_MONTHS") private Integer maxTenureMonths;
    @Column(name = "PRDRT_MIN_AMOUNT", precision = 15, scale = 2) private BigDecimal minAmount;
    @Column(name = "PRDRT_MAX_AMOUNT", precision = 15, scale = 2) private BigDecimal maxAmount;
    @Column(name = "PRDRT_BASE_RATE", nullable = false, precision = 9, scale = 6) private BigDecimal baseRate;
    @Column(name = "PRDRT_ADDITIONAL_RATE_PERCENT", precision = 9, scale = 6) private BigDecimal additionalRatePercent;
    @Column(name = "PRDRT_EFFECTIVE_RATE", precision = 9, scale = 6) private BigDecimal effectiveRate;
    @Column(name = "PRDRT_EFFECTIVE_DATE") private LocalDate effectiveDate;
    @Column(name = "PRDRT_EXPIRY_DATE") private LocalDate expiryDate;
}

package com.bank.product.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "PRD_STSH")
@Getter @Setter @NoArgsConstructor
public class ProductStatusHistory {
    @Id
    @Column(name = "PRDST_HISTORY_ID", length = 36)
    private String historyId;

    @Column(name = "PRDST_PRODUCT_CODE", nullable = false, length = 20)
    private String productCode;

    @Column(name = "PRDST_PREVIOUS_STATUS", length = 30)
    private String previousStatus;

    @Column(name = "PRDST_NEW_STATUS", nullable = false, length = 30)
    private String newStatus;

    @Column(name = "PRDST_CHANGED_BY", nullable = false, length = 100)
    private String changedBy;

    @Column(name = "PRDST_CHANGED_AT", nullable = false)
    private LocalDateTime changedAt;

    @Column(name = "PRDST_REMARKS", length = 500)
    private String remarks;
}

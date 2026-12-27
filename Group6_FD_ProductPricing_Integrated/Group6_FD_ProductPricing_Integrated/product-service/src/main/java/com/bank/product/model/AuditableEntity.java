package com.bank.product.model;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import com.bank.product.time.BusinessTime;

@MappedSuperclass @Getter @Setter
public abstract class AuditableEntity {
    @Column(name="EFCTV_DT", nullable=false) private LocalDate auditEffectiveDate;
    @Column(name="CRUD_VALUE", nullable=false, length=1, columnDefinition="CHAR(1)") private String auditCrud;
    @Column(name="USER_ID", nullable=false, length=100) private String auditUserId;
    @Column(name="WS_ID", nullable=false, length=100) private String auditWorkstationId;
    @Column(name="PRGM_ID", nullable=false, length=100) private String auditProgramId;
    @Column(name="HOST_TS", nullable=false) private OffsetDateTime auditHostTimestamp;
    @Column(name="LOCAL_TS", nullable=false) private OffsetDateTime auditLocalTimestamp;
    @Column(name="ACPT_TS", nullable=false) private OffsetDateTime auditAcceptanceTimestamp;
    @Column(name="ACPT_TS_UTC_OFST", nullable=false) private OffsetDateTime auditAcceptanceOffsetTimestamp;
    @Column(name="UUID", nullable=false, unique=true, length=100) private String auditUuid;

    @PrePersist void createAudit() {
        OffsetDateTime now=BusinessTime.offsetNow();
        if(auditEffectiveDate==null) auditEffectiveDate=now.toLocalDate(); if(auditCrud==null) auditCrud="C";
        if(auditUserId==null) auditUserId="SYSTEM"; if(auditWorkstationId==null) auditWorkstationId="API";
        if(auditProgramId==null) auditProgramId="product-service"; auditHostTimestamp=now; auditLocalTimestamp=now;
        auditAcceptanceTimestamp=now; auditAcceptanceOffsetTimestamp=now; if(auditUuid==null) auditUuid=UUID.randomUUID().toString();
    }
    @PreUpdate void updateAudit() { auditCrud="U"; auditHostTimestamp=BusinessTime.offsetNow(); auditLocalTimestamp=auditHostTimestamp; }
}

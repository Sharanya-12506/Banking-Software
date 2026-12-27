package com.example.demo.entity;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import com.example.demo.time.BusinessTime;

/** CUSTOMER_CONTACT_INFO, insert-only: one row per version, highest id per classification is current. */
@Entity
@EntityListeners(AuditEntityListener.class)
@Table(name = "CUSTOMER_CONTACT_INFO", indexes = @Index(name = "IDX_CCON_CUST", columnList = "CUST_ID"))
public class CustomerContactInfo implements VersionedRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "CCON_ID")
    private Long cconId;

    @Column(name = "CUST_ID", length = 32, nullable = false)
    private String custId;

    @Column(name = "CSTCL_ID", nullable = false)
    private Long cstclId;

    @Column(name = "CCON_VALUE", length = 255, nullable = false)
    private String cconValue;

    @Column(name = "CCON_START_DT", nullable = false)
    private LocalDate cconStartDt;

    @Column(name = "CCON_END_DT")
    private LocalDate cconEndDt;

    @Column(name = "CCON_EFCTV_DT", nullable = false)
    private LocalDate cconEfctvDt;

    @Column(name = "CCON_USR_ID", length = 50)
    private String cconUsrId;

    @Column(name = "CCON_WS_ID", length = 32)
    private String cconWsId;

    @Column(name = "CCON_LOCAL_TS")
    private LocalDateTime cconLocalTs;

    @Column(name = "CCON_HOST_TS")
    private LocalDateTime cconHostTs;

    @Column(name = "CCON_PRGM_ID", length = 32)
    private String cconPrgmId;

    @Column(name = "CCON_ACPT_TS")
    private LocalDateTime cconAcptTs;

    @Column(name = "CCON_ACPT_TS_UTC_OFST", length = 6)
    private String cconAcptTsUtcOfst;

    @Column(name = "CCON_UUID", length = 36)
    private String cconUuid;

    @Column(name = "CCON_CRUD_VAL", length = 1, nullable = false)
    private String cconCrudVal;

    public CustomerContactInfo() {
    }

    public Long getCconId() { return cconId; }
    public void setCconId(Long v) { this.cconId = v; }

    public String getCustId() { return custId; }
    public void setCustId(String v) { this.custId = v; }

    public Long getCstclId() { return cstclId; }
    public void setCstclId(Long v) { this.cstclId = v; }

    public String getCconValue() { return cconValue; }
    public void setCconValue(String v) { this.cconValue = v; }

    public LocalDate getCconStartDt() { return cconStartDt; }
    public void setCconStartDt(LocalDate v) { this.cconStartDt = v; }

    public LocalDate getCconEndDt() { return cconEndDt; }
    public void setCconEndDt(LocalDate v) { this.cconEndDt = v; }

    public LocalDate getCconEfctvDt() { return cconEfctvDt; }
    public void setCconEfctvDt(LocalDate v) { this.cconEfctvDt = v; }

    public String getCconUsrId() { return cconUsrId; }
    public void setCconUsrId(String v) { this.cconUsrId = v; }

    public String getCconWsId() { return cconWsId; }
    public void setCconWsId(String v) { this.cconWsId = v; }

    public LocalDateTime getCconLocalTs() { return cconLocalTs; }
    public void setCconLocalTs(LocalDateTime v) { this.cconLocalTs = v; }

    public LocalDateTime getCconHostTs() { return cconHostTs; }
    public void setCconHostTs(LocalDateTime v) { this.cconHostTs = v; }

    public String getCconPrgmId() { return cconPrgmId; }
    public void setCconPrgmId(String v) { this.cconPrgmId = v; }

    public LocalDateTime getCconAcptTs() { return cconAcptTs; }
    public void setCconAcptTs(LocalDateTime v) { this.cconAcptTs = v; }

    public String getCconAcptTsUtcOfst() { return cconAcptTsUtcOfst; }
    public void setCconAcptTsUtcOfst(String v) { this.cconAcptTsUtcOfst = v; }

    public String getCconUuid() { return cconUuid; }
    public void setCconUuid(String v) { this.cconUuid = v; }

    public String getCconCrudVal() { return cconCrudVal; }
    public void setCconCrudVal(String v) { this.cconCrudVal = v; }

    @Override public Long getRowId() { return cconId; }
    @Override public Long getClassificationId() { return cstclId; }
    @Override public String getCrudVal() { return cconCrudVal; }

    /** Stamps the standard Fintech-Lab audit columns for a freshly inserted row. */
    public void stamp(String actor, String crud) { AuditEntityListener.stampNow(this, actor, crud); }
}

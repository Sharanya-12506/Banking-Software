package com.example.demo.entity;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import com.example.demo.time.BusinessTime;

/** CUSTOMER_ADDRESS, insert-only: one row per version, highest id per classification is current. */
@Entity
@EntityListeners(AuditEntityListener.class)
@Table(name = "CUSTOMER_ADDRESS", indexes = @Index(name = "IDX_CADR_CUST", columnList = "CUST_ID"))
public class CustomerAddress implements VersionedRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "CADR_ID")
    private Long cadrId;

    @Column(name = "CUST_ID", length = 32, nullable = false)
    private String custId;

    @Column(name = "CSTCL_ID", nullable = false)
    private Long cstclId;

    @Column(name = "CADR_VALUE", length = 255, nullable = false)
    private String cadrValue;

    @Column(name = "CADR_EFCTV_DT", nullable = false)
    private LocalDate cadrEfctvDt;

    @Column(name = "CADR_USR_ID", length = 50)
    private String cadrUsrId;

    @Column(name = "CADR_WS_ID", length = 32)
    private String cadrWsId;

    @Column(name = "CADR_LOCAL_TS")
    private LocalDateTime cadrLocalTs;

    @Column(name = "CADR_HOST_TS")
    private LocalDateTime cadrHostTs;

    @Column(name = "CADR_PRGM_ID", length = 32)
    private String cadrPrgmId;

    @Column(name = "CADR_ACPT_TS")
    private LocalDateTime cadrAcptTs;

    @Column(name = "CADR_ACPT_TS_UTC_OFST", length = 6)
    private String cadrAcptTsUtcOfst;

    @Column(name = "CADR_UUID", length = 36)
    private String cadrUuid;

    @Column(name = "CADR_CRUD_VAL", length = 1, nullable = false)
    private String cadrCrudVal;

    public CustomerAddress() {
    }

    public Long getCadrId() { return cadrId; }
    public void setCadrId(Long v) { this.cadrId = v; }

    public String getCustId() { return custId; }
    public void setCustId(String v) { this.custId = v; }

    public Long getCstclId() { return cstclId; }
    public void setCstclId(Long v) { this.cstclId = v; }

    public String getCadrValue() { return cadrValue; }
    public void setCadrValue(String v) { this.cadrValue = v; }

    public LocalDate getCadrEfctvDt() { return cadrEfctvDt; }
    public void setCadrEfctvDt(LocalDate v) { this.cadrEfctvDt = v; }

    public String getCadrUsrId() { return cadrUsrId; }
    public void setCadrUsrId(String v) { this.cadrUsrId = v; }

    public String getCadrWsId() { return cadrWsId; }
    public void setCadrWsId(String v) { this.cadrWsId = v; }

    public LocalDateTime getCadrLocalTs() { return cadrLocalTs; }
    public void setCadrLocalTs(LocalDateTime v) { this.cadrLocalTs = v; }

    public LocalDateTime getCadrHostTs() { return cadrHostTs; }
    public void setCadrHostTs(LocalDateTime v) { this.cadrHostTs = v; }

    public String getCadrPrgmId() { return cadrPrgmId; }
    public void setCadrPrgmId(String v) { this.cadrPrgmId = v; }

    public LocalDateTime getCadrAcptTs() { return cadrAcptTs; }
    public void setCadrAcptTs(LocalDateTime v) { this.cadrAcptTs = v; }

    public String getCadrAcptTsUtcOfst() { return cadrAcptTsUtcOfst; }
    public void setCadrAcptTsUtcOfst(String v) { this.cadrAcptTsUtcOfst = v; }

    public String getCadrUuid() { return cadrUuid; }
    public void setCadrUuid(String v) { this.cadrUuid = v; }

    public String getCadrCrudVal() { return cadrCrudVal; }
    public void setCadrCrudVal(String v) { this.cadrCrudVal = v; }

    @Override public Long getRowId() { return cadrId; }
    @Override public Long getClassificationId() { return cstclId; }
    @Override public String getCrudVal() { return cadrCrudVal; }

    /** Stamps the standard Fintech-Lab audit columns for a freshly inserted row. */
    public void stamp(String actor, String crud) { AuditEntityListener.stampNow(this, actor, crud); }
}

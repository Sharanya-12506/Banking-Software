package com.example.demo.entity;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import com.example.demo.time.BusinessTime;

/** Lookup of typed values (name/address/contact/ID-document types). Insert-only. */
@Entity
@EntityListeners(AuditEntityListener.class)
@Table(name = "CUSTOMER_CLASSIFICATION")
public class CustomerClassification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "CSTCL_ID")
    private Long cstclId;

    @Column(name = "CSTCL_TYP", length = 50, nullable = false)
    private String cstclTyp;

    @Column(name = "CSTCL_TYP_VALUE", length = 100, nullable = false)
    private String cstclTypValue;

    @Column(name = "CSTCL_EFCTV_DT", nullable = false)
    private LocalDate cstclEfctvDt;

    @Column(name = "CSTCL_USR_ID", length = 50)
    private String cstclUsrId;

    @Column(name = "CSTCL_WS_ID", length = 32)
    private String cstclWsId;

    @Column(name = "CSTCL_LOCAL_TS")
    private LocalDateTime cstclLocalTs;

    @Column(name = "CSTCL_HOST_TS")
    private LocalDateTime cstclHostTs;

    @Column(name = "CSTCL_PRGM_ID", length = 32)
    private String cstclPrgmId;

    @Column(name = "CSTCL_ACPT_TS")
    private LocalDateTime cstclAcptTs;

    @Column(name = "CSTCL_ACPT_TS_UTC_OFST", length = 6)
    private String cstclAcptTsUtcOfst;

    @Column(name = "CSTCL_UUID", length = 36)
    private String cstclUuid;

    @Column(name = "CSTCL_CRUD_VAL", length = 1, nullable = false)
    private String cstclCrudVal;

    public CustomerClassification() {
    }

    public Long getCstclId() { return cstclId; }
    public void setCstclId(Long v) { this.cstclId = v; }

    public String getCstclTyp() { return cstclTyp; }
    public void setCstclTyp(String v) { this.cstclTyp = v; }

    public String getCstclTypValue() { return cstclTypValue; }
    public void setCstclTypValue(String v) { this.cstclTypValue = v; }

    public LocalDate getCstclEfctvDt() { return cstclEfctvDt; }
    public void setCstclEfctvDt(LocalDate v) { this.cstclEfctvDt = v; }

    public String getCstclUsrId() { return cstclUsrId; }
    public void setCstclUsrId(String v) { this.cstclUsrId = v; }

    public String getCstclWsId() { return cstclWsId; }
    public void setCstclWsId(String v) { this.cstclWsId = v; }

    public LocalDateTime getCstclLocalTs() { return cstclLocalTs; }
    public void setCstclLocalTs(LocalDateTime v) { this.cstclLocalTs = v; }

    public LocalDateTime getCstclHostTs() { return cstclHostTs; }
    public void setCstclHostTs(LocalDateTime v) { this.cstclHostTs = v; }

    public String getCstclPrgmId() { return cstclPrgmId; }
    public void setCstclPrgmId(String v) { this.cstclPrgmId = v; }

    public LocalDateTime getCstclAcptTs() { return cstclAcptTs; }
    public void setCstclAcptTs(LocalDateTime v) { this.cstclAcptTs = v; }

    public String getCstclAcptTsUtcOfst() { return cstclAcptTsUtcOfst; }
    public void setCstclAcptTsUtcOfst(String v) { this.cstclAcptTsUtcOfst = v; }

    public String getCstclUuid() { return cstclUuid; }
    public void setCstclUuid(String v) { this.cstclUuid = v; }

    public String getCstclCrudVal() { return cstclCrudVal; }
    public void setCstclCrudVal(String v) { this.cstclCrudVal = v; }

    /** Stamps the standard Fintech-Lab audit columns for a freshly inserted row. */
    public void stamp(String actor, String crud) { AuditEntityListener.stampNow(this, actor, crud); }
}

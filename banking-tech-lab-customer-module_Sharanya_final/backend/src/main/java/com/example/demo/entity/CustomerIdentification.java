package com.example.demo.entity;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import com.example.demo.time.BusinessTime;

/** CUSTOMER_IDENTIFICATION, insert-only: one row per version, highest id per classification is current. */
@Entity
@EntityListeners(AuditEntityListener.class)
@Table(name = "CUSTOMER_IDENTIFICATION", indexes = @Index(name = "IDX_CSTID_CUST", columnList = "CUST_ID"))
public class CustomerIdentification implements VersionedRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "CSTID_ID")
    private Long cstidId;

    @Column(name = "CUST_ID", length = 32, nullable = false)
    private String custId;

    @Column(name = "CSTCL_ID", nullable = false)
    private Long cstclId;

    @Column(name = "CSTID_ID_ITEM", length = 100, nullable = false)
    private String cstidIdItem;

    @Column(name = "CSTID_EFCTV_DT", nullable = false)
    private LocalDate cstidEfctvDt;

    @Column(name = "CSTID_USR_ID", length = 50)
    private String cstidUsrId;

    @Column(name = "CSTID_WS_ID", length = 32)
    private String cstidWsId;

    @Column(name = "CSTID_LOCAL_TS")
    private LocalDateTime cstidLocalTs;

    @Column(name = "CSTID_HOST_TS")
    private LocalDateTime cstidHostTs;

    @Column(name = "CSTID_PRGM_ID", length = 32)
    private String cstidPrgmId;

    @Column(name = "CSTID_ACPT_TS")
    private LocalDateTime cstidAcptTs;

    @Column(name = "CSTID_ACPT_TS_UTC_OFST", length = 6)
    private String cstidAcptTsUtcOfst;

    @Column(name = "CSTID_UUID", length = 36)
    private String cstidUuid;

    @Column(name = "CSTID_CRUD_VAL", length = 1, nullable = false)
    private String cstidCrudVal;

    public CustomerIdentification() {
    }

    public Long getCstidId() { return cstidId; }
    public void setCstidId(Long v) { this.cstidId = v; }

    public String getCustId() { return custId; }
    public void setCustId(String v) { this.custId = v; }

    public Long getCstclId() { return cstclId; }
    public void setCstclId(Long v) { this.cstclId = v; }

    public String getCstidIdItem() { return cstidIdItem; }
    public void setCstidIdItem(String v) { this.cstidIdItem = v; }

    public LocalDate getCstidEfctvDt() { return cstidEfctvDt; }
    public void setCstidEfctvDt(LocalDate v) { this.cstidEfctvDt = v; }

    public String getCstidUsrId() { return cstidUsrId; }
    public void setCstidUsrId(String v) { this.cstidUsrId = v; }

    public String getCstidWsId() { return cstidWsId; }
    public void setCstidWsId(String v) { this.cstidWsId = v; }

    public LocalDateTime getCstidLocalTs() { return cstidLocalTs; }
    public void setCstidLocalTs(LocalDateTime v) { this.cstidLocalTs = v; }

    public LocalDateTime getCstidHostTs() { return cstidHostTs; }
    public void setCstidHostTs(LocalDateTime v) { this.cstidHostTs = v; }

    public String getCstidPrgmId() { return cstidPrgmId; }
    public void setCstidPrgmId(String v) { this.cstidPrgmId = v; }

    public LocalDateTime getCstidAcptTs() { return cstidAcptTs; }
    public void setCstidAcptTs(LocalDateTime v) { this.cstidAcptTs = v; }

    public String getCstidAcptTsUtcOfst() { return cstidAcptTsUtcOfst; }
    public void setCstidAcptTsUtcOfst(String v) { this.cstidAcptTsUtcOfst = v; }

    public String getCstidUuid() { return cstidUuid; }
    public void setCstidUuid(String v) { this.cstidUuid = v; }

    public String getCstidCrudVal() { return cstidCrudVal; }
    public void setCstidCrudVal(String v) { this.cstidCrudVal = v; }

    @Override public Long getRowId() { return cstidId; }
    @Override public Long getClassificationId() { return cstclId; }
    @Override public String getCrudVal() { return cstidCrudVal; }

    /** Stamps the standard Fintech-Lab audit columns for a freshly inserted row. */
    public void stamp(String actor, String crud) { AuditEntityListener.stampNow(this, actor, crud); }
}

package com.example.demo.entity;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import com.example.demo.time.BusinessTime;

/** CUSTOMER_NAME, insert-only: one row per version, highest id per classification is current. */
@Entity
@EntityListeners(AuditEntityListener.class)
@Table(name = "CUSTOMER_NAME", indexes = @Index(name = "IDX_CNM_CUST", columnList = "CUST_ID"))
public class CustomerName implements VersionedRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "CNM_ID")
    private Long cnmId;

    @Column(name = "CUST_ID", length = 32, nullable = false)
    private String custId;

    @Column(name = "CSTCL_ID", nullable = false)
    private Long cstclId;

    @Column(name = "CNM_VALUE", length = 255, nullable = false)
    private String cnmValue;

    @Column(name = "CNM_EFCTV_DT", nullable = false)
    private LocalDate cnmEfctvDt;

    @Column(name = "CNM_USR_ID", length = 50)
    private String cnmUsrId;

    @Column(name = "CNM_WS_ID", length = 32)
    private String cnmWsId;

    @Column(name = "CNM_LOCAL_TS")
    private LocalDateTime cnmLocalTs;

    @Column(name = "CNM_HOST_TS")
    private LocalDateTime cnmHostTs;

    @Column(name = "CNM_PRGM_ID", length = 32)
    private String cnmPrgmId;

    @Column(name = "CNM_ACPT_TS")
    private LocalDateTime cnmAcptTs;

    @Column(name = "CNM_ACPT_TS_UTC_OFST", length = 6)
    private String cnmAcptTsUtcOfst;

    @Column(name = "CNM_UUID", length = 36)
    private String cnmUuid;

    @Column(name = "CNM_CRUD_VAL", length = 1, nullable = false)
    private String cnmCrudVal;

    public CustomerName() {
    }

    public Long getCnmId() { return cnmId; }
    public void setCnmId(Long v) { this.cnmId = v; }

    public String getCustId() { return custId; }
    public void setCustId(String v) { this.custId = v; }

    public Long getCstclId() { return cstclId; }
    public void setCstclId(Long v) { this.cstclId = v; }

    public String getCnmValue() { return cnmValue; }
    public void setCnmValue(String v) { this.cnmValue = v; }

    public LocalDate getCnmEfctvDt() { return cnmEfctvDt; }
    public void setCnmEfctvDt(LocalDate v) { this.cnmEfctvDt = v; }

    public String getCnmUsrId() { return cnmUsrId; }
    public void setCnmUsrId(String v) { this.cnmUsrId = v; }

    public String getCnmWsId() { return cnmWsId; }
    public void setCnmWsId(String v) { this.cnmWsId = v; }

    public LocalDateTime getCnmLocalTs() { return cnmLocalTs; }
    public void setCnmLocalTs(LocalDateTime v) { this.cnmLocalTs = v; }

    public LocalDateTime getCnmHostTs() { return cnmHostTs; }
    public void setCnmHostTs(LocalDateTime v) { this.cnmHostTs = v; }

    public String getCnmPrgmId() { return cnmPrgmId; }
    public void setCnmPrgmId(String v) { this.cnmPrgmId = v; }

    public LocalDateTime getCnmAcptTs() { return cnmAcptTs; }
    public void setCnmAcptTs(LocalDateTime v) { this.cnmAcptTs = v; }

    public String getCnmAcptTsUtcOfst() { return cnmAcptTsUtcOfst; }
    public void setCnmAcptTsUtcOfst(String v) { this.cnmAcptTsUtcOfst = v; }

    public String getCnmUuid() { return cnmUuid; }
    public void setCnmUuid(String v) { this.cnmUuid = v; }

    public String getCnmCrudVal() { return cnmCrudVal; }
    public void setCnmCrudVal(String v) { this.cnmCrudVal = v; }

    @Override public Long getRowId() { return cnmId; }
    @Override public Long getClassificationId() { return cstclId; }
    @Override public String getCrudVal() { return cnmCrudVal; }

    /** Stamps the standard Fintech-Lab audit columns for a freshly inserted row. */
    public void stamp(String actor, String crud) { AuditEntityListener.stampNow(this, actor, crud); }
}

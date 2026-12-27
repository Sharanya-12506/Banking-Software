package com.example.demo.entity;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import com.example.demo.time.BusinessTime;

/** CUSTOMER_PROOF_OF_ID, insert-only: one row per version, highest id per classification is current. */
@Entity
@EntityListeners(AuditEntityListener.class)
@Table(name = "CUSTOMER_PROOF_OF_ID", indexes = @Index(name = "IDX_CPOI_CUST", columnList = "CUST_ID"))
public class CustomerProofOfId implements VersionedRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "CPOI_ID")
    private Long cpoiId;

    @Column(name = "CUST_ID", length = 32, nullable = false)
    private String custId;

    @Column(name = "CSTCL_ID", nullable = false)
    private Long cstclId;

    @Column(name = "CPOI_VALUE", length = 255, nullable = false)
    private String cpoiValue;

    @Column(name = "CPOI_START_DT", nullable = false)
    private LocalDate cpoiStartDt;

    @Column(name = "CPOI_END_DT", nullable = false)
    private LocalDate cpoiEndDt;

    @Column(name = "CPOI_EFCTV_DT", nullable = false)
    private LocalDate cpoiEfctvDt;

    @Column(name = "CPOI_USR_ID", length = 50)
    private String cpoiUsrId;

    @Column(name = "CPOI_WS_ID", length = 32)
    private String cpoiWsId;

    @Column(name = "CPOI_LOCAL_TS")
    private LocalDateTime cpoiLocalTs;

    @Column(name = "CPOI_HOST_TS")
    private LocalDateTime cpoiHostTs;

    @Column(name = "CPOI_PRGM_ID", length = 32)
    private String cpoiPrgmId;

    @Column(name = "CPOI_ACPT_TS")
    private LocalDateTime cpoiAcptTs;

    @Column(name = "CPOI_ACPT_TS_UTC_OFST", length = 6)
    private String cpoiAcptTsUtcOfst;

    @Column(name = "CPOI_UUID", length = 36)
    private String cpoiUuid;

    @Column(name = "CPOI_CRUD_VAL", length = 1, nullable = false)
    private String cpoiCrudVal;

    public CustomerProofOfId() {
    }

    public Long getCpoiId() { return cpoiId; }
    public void setCpoiId(Long v) { this.cpoiId = v; }

    public String getCustId() { return custId; }
    public void setCustId(String v) { this.custId = v; }

    public Long getCstclId() { return cstclId; }
    public void setCstclId(Long v) { this.cstclId = v; }

    public String getCpoiValue() { return cpoiValue; }
    public void setCpoiValue(String v) { this.cpoiValue = v; }

    public LocalDate getCpoiStartDt() { return cpoiStartDt; }
    public void setCpoiStartDt(LocalDate v) { this.cpoiStartDt = v; }

    public LocalDate getCpoiEndDt() { return cpoiEndDt; }
    public void setCpoiEndDt(LocalDate v) { this.cpoiEndDt = v; }

    public LocalDate getCpoiEfctvDt() { return cpoiEfctvDt; }
    public void setCpoiEfctvDt(LocalDate v) { this.cpoiEfctvDt = v; }

    public String getCpoiUsrId() { return cpoiUsrId; }
    public void setCpoiUsrId(String v) { this.cpoiUsrId = v; }

    public String getCpoiWsId() { return cpoiWsId; }
    public void setCpoiWsId(String v) { this.cpoiWsId = v; }

    public LocalDateTime getCpoiLocalTs() { return cpoiLocalTs; }
    public void setCpoiLocalTs(LocalDateTime v) { this.cpoiLocalTs = v; }

    public LocalDateTime getCpoiHostTs() { return cpoiHostTs; }
    public void setCpoiHostTs(LocalDateTime v) { this.cpoiHostTs = v; }

    public String getCpoiPrgmId() { return cpoiPrgmId; }
    public void setCpoiPrgmId(String v) { this.cpoiPrgmId = v; }

    public LocalDateTime getCpoiAcptTs() { return cpoiAcptTs; }
    public void setCpoiAcptTs(LocalDateTime v) { this.cpoiAcptTs = v; }

    public String getCpoiAcptTsUtcOfst() { return cpoiAcptTsUtcOfst; }
    public void setCpoiAcptTsUtcOfst(String v) { this.cpoiAcptTsUtcOfst = v; }

    public String getCpoiUuid() { return cpoiUuid; }
    public void setCpoiUuid(String v) { this.cpoiUuid = v; }

    public String getCpoiCrudVal() { return cpoiCrudVal; }
    public void setCpoiCrudVal(String v) { this.cpoiCrudVal = v; }

    @Override public Long getRowId() { return cpoiId; }
    @Override public Long getClassificationId() { return cstclId; }
    @Override public String getCrudVal() { return cpoiCrudVal; }

    /** Stamps the standard Fintech-Lab audit columns for a freshly inserted row. */
    public void stamp(String actor, String crud) { AuditEntityListener.stampNow(this, actor, crud); }
}

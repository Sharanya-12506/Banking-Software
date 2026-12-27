package com.example.demo.entity;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import com.example.demo.time.BusinessTime;

/** Insert-only version log of CUSTOMER_DETAILS: one row per create/update/delete, never modified. */
@Entity
@EntityListeners(AuditEntityListener.class)
@Table(name = "CUSTOMER_DETAILS_HIST", indexes = @Index(name = "IDX_CUSTH_CUST", columnList = "CUST_ID"))
public class CustomerDetailsHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "CUSTH_ROW_ID")
    private Long custhRowId;

    @Column(name = "CUST_ID", length = 32, nullable = false)
    private String custId;

    @Column(name = "USR_ID")
    private Long usrId;

    @Column(name = "CUST_TYP", length = 30)
    private String custTyp;

    @Column(name = "CUST_FULL_NAME", length = 255, nullable = false)
    private String custFullName;

    @Column(name = "CUST_BIRTH_DT")
    private LocalDate custBirthDt;

    @Column(name = "CUST_GENDER", length = 10)
    private String custGender;

    @Column(name = "CUST_PREFERRED_LANG", length = 30)
    private String custPreferredLang;

    @Column(name = "CUST_STS", length = 20, nullable = false)
    private String custSts;

    /** Why the status was last set to SUSPENDED or CLOSED (staff must give one); null otherwise. */
    @Column(name = "CUST_STS_RSN", length = 500)
    private String custStsRsn;

    @Column(name = "CUST_CTRY_OF_ORIGIN", length = 50)
    private String custCtryOfOrigin;

    @Column(name = "CUST_CATEGORY_CODE", length = 20)
    private String custCategoryCode;

    @Column(name = "CUST_EFCTV_DT", nullable = false)
    private LocalDate custEfctvDt;

    @Column(name = "CUSTH_USR_ID", length = 50)
    private String custhUsrId;

    @Column(name = "CUSTH_WS_ID", length = 32)
    private String custhWsId;

    @Column(name = "CUSTH_LOCAL_TS")
    private LocalDateTime custhLocalTs;

    @Column(name = "CUSTH_HOST_TS")
    private LocalDateTime custhHostTs;

    @Column(name = "CUSTH_PRGM_ID", length = 32)
    private String custhPrgmId;

    @Column(name = "CUSTH_ACPT_TS")
    private LocalDateTime custhAcptTs;

    @Column(name = "CUSTH_ACPT_TS_UTC_OFST", length = 6)
    private String custhAcptTsUtcOfst;

    @Column(name = "CUSTH_UUID", length = 36)
    private String custhUuid;

    @Column(name = "CUSTH_CRUD_VAL", length = 1, nullable = false)
    private String custhCrudVal;

    public CustomerDetailsHistory() {
    }

    public Long getCusthRowId() { return custhRowId; }
    public void setCusthRowId(Long v) { this.custhRowId = v; }

    public String getCustId() { return custId; }
    public void setCustId(String v) { this.custId = v; }

    public Long getUsrId() { return usrId; }
    public void setUsrId(Long v) { this.usrId = v; }

    public String getCustTyp() { return custTyp; }
    public void setCustTyp(String v) { this.custTyp = v; }

    public String getCustFullName() { return custFullName; }
    public void setCustFullName(String v) { this.custFullName = v; }

    public LocalDate getCustBirthDt() { return custBirthDt; }
    public void setCustBirthDt(LocalDate v) { this.custBirthDt = v; }

    public String getCustGender() { return custGender; }
    public void setCustGender(String v) { this.custGender = v; }

    public String getCustPreferredLang() { return custPreferredLang; }
    public void setCustPreferredLang(String v) { this.custPreferredLang = v; }

    public String getCustStsRsn() { return custStsRsn; }
    public void setCustStsRsn(String v) { this.custStsRsn = v; }
    public String getCustSts() { return custSts; }
    public void setCustSts(String v) { this.custSts = v; }

    public String getCustCtryOfOrigin() { return custCtryOfOrigin; }
    public void setCustCtryOfOrigin(String v) { this.custCtryOfOrigin = v; }

    public String getCustCategoryCode() { return custCategoryCode; }
    public void setCustCategoryCode(String v) { this.custCategoryCode = v; }

    public LocalDate getCustEfctvDt() { return custEfctvDt; }
    public void setCustEfctvDt(LocalDate v) { this.custEfctvDt = v; }

    public String getCusthUsrId() { return custhUsrId; }
    public void setCusthUsrId(String v) { this.custhUsrId = v; }

    public String getCusthWsId() { return custhWsId; }
    public void setCusthWsId(String v) { this.custhWsId = v; }

    public LocalDateTime getCusthLocalTs() { return custhLocalTs; }
    public void setCusthLocalTs(LocalDateTime v) { this.custhLocalTs = v; }

    public LocalDateTime getCusthHostTs() { return custhHostTs; }
    public void setCusthHostTs(LocalDateTime v) { this.custhHostTs = v; }

    public String getCusthPrgmId() { return custhPrgmId; }
    public void setCusthPrgmId(String v) { this.custhPrgmId = v; }

    public LocalDateTime getCusthAcptTs() { return custhAcptTs; }
    public void setCusthAcptTs(LocalDateTime v) { this.custhAcptTs = v; }

    public String getCusthAcptTsUtcOfst() { return custhAcptTsUtcOfst; }
    public void setCusthAcptTsUtcOfst(String v) { this.custhAcptTsUtcOfst = v; }

    public String getCusthUuid() { return custhUuid; }
    public void setCusthUuid(String v) { this.custhUuid = v; }

    public String getCusthCrudVal() { return custhCrudVal; }
    public void setCusthCrudVal(String v) { this.custhCrudVal = v; }

    /** Stamps the standard Fintech-Lab audit columns for a freshly inserted row. */
    public void stamp(String actor, String crud) { AuditEntityListener.stampNow(this, actor, crud); }
}

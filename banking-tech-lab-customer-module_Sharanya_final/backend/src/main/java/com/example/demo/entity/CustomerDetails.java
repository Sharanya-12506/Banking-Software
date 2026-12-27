package com.example.demo.entity;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import com.example.demo.time.BusinessTime;

/**
 * CUSTOMER_DETAILS: primary key CUST_ID, exactly as in the ER diagram. This is the "current state" row that
 * every other module references. Every create/update/delete also inserts a snapshot into CUSTOMER_DETAILS_HIST
 * (insert-only), so no version is ever lost.
 */
@Entity
@EntityListeners(AuditEntityListener.class)
@Table(name = "CUSTOMER_DETAILS")
public class CustomerDetails {

    @Id
    @Column(name = "CUST_ID", length = 32)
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

    @Column(name = "CUST_USR_ID", length = 50)
    private String custUsrId;

    @Column(name = "CUST_WS_ID", length = 32)
    private String custWsId;

    @Column(name = "CUST_LOCAL_TS")
    private LocalDateTime custLocalTs;

    @Column(name = "CUST_HOST_TS")
    private LocalDateTime custHostTs;

    @Column(name = "CUST_PRGM_ID", length = 32)
    private String custPrgmId;

    @Column(name = "CUST_ACPT_TS")
    private LocalDateTime custAcptTs;

    @Column(name = "CUST_ACPT_TS_UTC_OFST", length = 6)
    private String custAcptTsUtcOfst;

    @Column(name = "CUST_UUID", length = 36)
    private String custUuid;

    @Column(name = "CUST_CRUD_VAL", length = 1, nullable = false)
    private String custCrudVal;

    public CustomerDetails() {
    }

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

    public String getCustUsrId() { return custUsrId; }
    public void setCustUsrId(String v) { this.custUsrId = v; }

    public String getCustWsId() { return custWsId; }
    public void setCustWsId(String v) { this.custWsId = v; }

    public LocalDateTime getCustLocalTs() { return custLocalTs; }
    public void setCustLocalTs(LocalDateTime v) { this.custLocalTs = v; }

    public LocalDateTime getCustHostTs() { return custHostTs; }
    public void setCustHostTs(LocalDateTime v) { this.custHostTs = v; }

    public String getCustPrgmId() { return custPrgmId; }
    public void setCustPrgmId(String v) { this.custPrgmId = v; }

    public LocalDateTime getCustAcptTs() { return custAcptTs; }
    public void setCustAcptTs(LocalDateTime v) { this.custAcptTs = v; }

    public String getCustAcptTsUtcOfst() { return custAcptTsUtcOfst; }
    public void setCustAcptTsUtcOfst(String v) { this.custAcptTsUtcOfst = v; }

    public String getCustUuid() { return custUuid; }
    public void setCustUuid(String v) { this.custUuid = v; }

    public String getCustCrudVal() { return custCrudVal; }
    public void setCustCrudVal(String v) { this.custCrudVal = v; }

    /** Stamps the standard Fintech-Lab audit columns for a freshly inserted row. */
    public void stamp(String actor, String crud) { AuditEntityListener.stampNow(this, actor, crud); }
}

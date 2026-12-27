package com.example.demo.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/** Insert-only snapshot of AUTH_USERS, captured on every create or edit. */
@Entity
@EntityListeners(AuditEntityListener.class)
@Table(name = "AUTH_USERS_HIST", indexes = @Index(name = "IDX_USRH_USER", columnList = "USR_ID"))
public class AuthUserHistory {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) @Column(name = "USRH_ROW_ID") private Long rowId;
    @Column(name = "USR_ID", nullable = false) private Long usrId;
    @Column(name = "USR_USERNAME", nullable = false) private String username;
    @Column(name = "USR_EMAIL", nullable = false) private String email;
    @Column(name = "USR_PHONE", length = 16) private String phone;
    @Column(name = "USR_PASSWORD_HASH", nullable = false) private String passwordHash;
    @Column(name = "USR_ROLE") private String role;
    @Column(name = "USR_STS") private String status;
    @Column(name = "USR_EMAIL_VERIFIED") private Boolean emailVerified;
    @Column(name = "USRH_USR_ID", length = 50) private String actor;
    @Column(name = "USRH_WS_ID", length = 32) private String workstation;
    @Column(name = "USRH_LOCAL_TS") private LocalDateTime localTs;
    @Column(name = "USRH_HOST_TS") private LocalDateTime hostTs;
    @Column(name = "USRH_PRGM_ID", length = 32) private String programId;
    @Column(name = "USRH_ACPT_TS") private LocalDateTime acceptedTs;
    @Column(name = "USRH_ACPT_TS_UTC_OFST", length = 6) private String offset;
    @Column(name = "USRH_UUID", length = 36) private String uuid;
    @Column(name = "USRH_CRUD_VAL", length = 1, nullable = false) private String action;

    public static AuthUserHistory snapshot(AuthUser user) {
        AuthUserHistory h = new AuthUserHistory();
        h.usrId = user.getUsrId(); h.username = user.getUsrUsername(); h.email = user.getUsrEmail();
        h.phone = user.getUsrPhone(); h.passwordHash = user.getUsrPasswordHash(); h.role = user.getUsrRole();
        h.status = user.getUsrSts(); h.emailVerified = user.getUsrEmailVerified();
        h.action = user.getUsrCrudVal() == null ? "C" : user.getUsrCrudVal();
        return h;
    }

    public String getUsername() { return username; }
    public Long getUsrId() { return usrId; }
    public String getActor() { return actor; }
    public String getWorkstation() { return workstation; }
    public String getProgramId() { return programId; }
    public String getUuid() { return uuid; }
    public String getAction() { return action; }
}

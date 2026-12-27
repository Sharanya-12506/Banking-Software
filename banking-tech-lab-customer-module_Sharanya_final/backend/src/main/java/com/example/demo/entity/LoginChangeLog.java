package com.example.demo.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * Insert-only record of a bank officer or admin changing a login that isn't linked to a customer: its email or phone
 * corrected, or the login closed. Old and new values are stored masked.
 */
@Entity
@Table(name = "AUTH_USER_CHANGE_LOG")
public class LoginChangeLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private Long usrId;
    /** EMAIL_CHANGED, PHONE_CHANGED or CLOSED. */
    @Column(nullable = false, length = 20)
    private String action;
    @Column(length = 100)
    private String oldValue;
    @Column(length = 100)
    private String newValue;
    @Column(nullable = false, length = 500)
    private String reason;
    @Column(nullable = false, length = 100)
    private String changedBy;
    @Column(nullable = false)
    private LocalDateTime changedAt;

    public LoginChangeLog() {
    }

    public LoginChangeLog(Long usrId, String action, String oldValue, String newValue, String reason, String changedBy,
                          LocalDateTime changedAt) {
        this.usrId = usrId;
        this.action = action;
        this.oldValue = oldValue;
        this.newValue = newValue;
        this.reason = reason;
        this.changedBy = changedBy;
        this.changedAt = changedAt;
    }

    public Long getId() { return id; }
    public Long getUsrId() { return usrId; }
    public String getAction() { return action; }
    public String getOldValue() { return oldValue; }
    public String getNewValue() { return newValue; }
    public String getReason() { return reason; }
    public String getChangedBy() { return changedBy; }
    public LocalDateTime getChangedAt() { return changedAt; }
}

package com.example.demo.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * The one pending OTP for changing a customer's details. GENERAL codes go to the registered email and allow any
 * change; EMAIL_CHANGE codes go to the new address and only allow setting that address.
 */
@Entity
@Table(name = "CUSTOMER_CHANGE_OTP")
public class ProfileChangeOtp {
    public static final String GENERAL = "GENERAL";
    public static final String EMAIL_CHANGE = "EMAIL_CHANGE";

    @Id
    @Column(nullable = false, length = 20)
    private String custId;

    @Column(nullable = false, length = 20)
    private String purpose;

    @Column(nullable = false, length = 254)
    private String targetEmail;

    @Column(nullable = false, length = 100)
    private String codeHash;

    @Column(length = 100)
    private String changeTokenHash;

    @Column(nullable = false)
    private LocalDateTime expiresAt;

    @Column(nullable = false)
    private LocalDateTime lastSentAt;

    @Column(nullable = false)
    private int attempts;

    @Column(length = 100)
    private String requestedBy;

    public String getCustId() { return custId; }
    public void setCustId(String custId) { this.custId = custId; }
    public String getPurpose() { return purpose; }
    public void setPurpose(String purpose) { this.purpose = purpose; }
    public String getTargetEmail() { return targetEmail; }
    public void setTargetEmail(String targetEmail) { this.targetEmail = targetEmail; }
    public String getCodeHash() { return codeHash; }
    public void setCodeHash(String codeHash) { this.codeHash = codeHash; }
    public String getChangeTokenHash() { return changeTokenHash; }
    public void setChangeTokenHash(String changeTokenHash) { this.changeTokenHash = changeTokenHash; }
    public LocalDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(LocalDateTime expiresAt) { this.expiresAt = expiresAt; }
    public LocalDateTime getLastSentAt() { return lastSentAt; }
    public void setLastSentAt(LocalDateTime lastSentAt) { this.lastSentAt = lastSentAt; }
    public int getAttempts() { return attempts; }
    public void setAttempts(int attempts) { this.attempts = attempts; }
    public String getRequestedBy() { return requestedBy; }
    public void setRequestedBy(String requestedBy) { this.requestedBy = requestedBy; }
}

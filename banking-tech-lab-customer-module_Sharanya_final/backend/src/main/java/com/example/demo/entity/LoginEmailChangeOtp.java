package com.example.demo.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/** The code sent to a login's new email address when a bank officer corrects it; one pending change per login. */
@Entity
@Table(name = "LOGIN_EMAIL_CHANGE_OTP")
public class LoginEmailChangeOtp {
    @Id
    private Long usrId;
    @Column(nullable = false, length = 254)
    private String newEmail;
    @Column(nullable = false, length = 100)
    private String codeHash;
    @Column(nullable = false)
    private LocalDateTime expiresAt;
    @Column(nullable = false)
    private LocalDateTime lastSentAt;
    @Column(nullable = false)
    private int attempts;

    public Long getUsrId() { return usrId; }
    public void setUsrId(Long usrId) { this.usrId = usrId; }
    public String getNewEmail() { return newEmail; }
    public void setNewEmail(String newEmail) { this.newEmail = newEmail; }
    public String getCodeHash() { return codeHash; }
    public void setCodeHash(String codeHash) { this.codeHash = codeHash; }
    public LocalDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(LocalDateTime expiresAt) { this.expiresAt = expiresAt; }
    public LocalDateTime getLastSentAt() { return lastSentAt; }
    public void setLastSentAt(LocalDateTime lastSentAt) { this.lastSentAt = lastSentAt; }
    public int getAttempts() { return attempts; }
    public void setAttempts(int attempts) { this.attempts = attempts; }
}

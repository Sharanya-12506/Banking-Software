package com.example.demo.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * A "forgot password" code, one row per email address asked for. Kept apart from REGISTRATION_EMAIL_OTP so a
 * registration code can never reset a password. A row exists for any email asked for, account or not, so the
 * request limits behave the same either way; only an active account (usrId set) ever gets a code.
 */
@Entity
@Table(name = "PASSWORD_RESET_OTP")
public class PasswordResetOtp {
    @Id
    @Column(nullable = false, length = 254)
    private String email;
    private Long usrId;
    @Column(length = 100)
    private String codeHash;
    @Column(length = 100)
    private String resetTokenHash;
    private LocalDateTime expiresAt;
    @Column(nullable = false)
    private LocalDateTime lastSentAt;
    @Column(nullable = false)
    private int attempts;
    /** Codes asked for since {@link #windowStart}, for the hourly limit. */
    @Column(nullable = false)
    private int sendCount;
    @Column(nullable = false)
    private LocalDateTime windowStart;

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public Long getUsrId() { return usrId; }
    public void setUsrId(Long usrId) { this.usrId = usrId; }
    public String getCodeHash() { return codeHash; }
    public void setCodeHash(String codeHash) { this.codeHash = codeHash; }
    public String getResetTokenHash() { return resetTokenHash; }
    public void setResetTokenHash(String resetTokenHash) { this.resetTokenHash = resetTokenHash; }
    public LocalDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(LocalDateTime expiresAt) { this.expiresAt = expiresAt; }
    public LocalDateTime getLastSentAt() { return lastSentAt; }
    public void setLastSentAt(LocalDateTime lastSentAt) { this.lastSentAt = lastSentAt; }
    public int getAttempts() { return attempts; }
    public void setAttempts(int attempts) { this.attempts = attempts; }
    public int getSendCount() { return sendCount; }
    public void setSendCount(int sendCount) { this.sendCount = sendCount; }
    public LocalDateTime getWindowStart() { return windowStart; }
    public void setWindowStart(LocalDateTime windowStart) { this.windowStart = windowStart; }
}

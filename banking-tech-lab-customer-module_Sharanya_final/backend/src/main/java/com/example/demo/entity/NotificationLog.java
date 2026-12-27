package com.example.demo.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * NOTIFICATIONS_LOG: one row per reference and channel. The key is "reference|channel", so a notice sent
 * twice (for example after a batch retry) is recorded once. The recipient is stored masked.
 */
@Entity
@Table(name = "NOTIFICATIONS_LOG", indexes = @Index(name = "IDX_NTFL_CUST", columnList = "CUST_ID"))
public class NotificationLog {

    @Id
    @Column(name = "NTF_KEY", length = 160)
    private String ntfKey;

    @Column(name = "CUST_ID", length = 32, nullable = false)
    private String custId;

    @Column(name = "NTF_CHANNEL", length = 20, nullable = false)
    private String channel;

    @Column(name = "NTF_RECIPIENT", length = 120)
    private String recipient;

    @Column(name = "NTF_SUBJECT", length = 200)
    private String subject;

    @Column(name = "NTF_BODY", length = 2000)
    private String body;

    /** LOGGED (console mode), SENT (really delivered), NO_CONTACT or FAILED. */
    @Column(name = "NTF_STATUS", length = 20, nullable = false)
    private String status;

    @Column(name = "NTF_DETAIL", length = 500)
    private String detail;

    @Column(name = "NTF_CREATED_AT", nullable = false)
    private LocalDateTime createdAt;

    /** User action that triggered delivery; SYSTEM for scheduled/background notices. */
    @Column(name = "NTF_TRIGGERED_BY", length = 100)
    private String triggeredBy;

    protected NotificationLog() {
    }

    public NotificationLog(String ntfKey, String custId, String channel, String recipient, String subject,
                           String body, String status, String detail, LocalDateTime createdAt) {
        this.ntfKey = ntfKey;
        this.custId = custId;
        this.channel = channel;
        this.recipient = recipient;
        this.subject = subject;
        this.body = body;
        this.status = status;
        this.detail = detail;
        this.createdAt = createdAt;
    }

    public String getNtfKey() { return ntfKey; }
    public String getCustId() { return custId; }
    public String getChannel() { return channel; }
    public String getRecipient() { return recipient; }
    public String getStatus() { return status; }
    public String getDetail() { return detail; }
    public String getTriggeredBy() { return triggeredBy; }
    public void setTriggeredBy(String triggeredBy) { this.triggeredBy = triggeredBy; }
}

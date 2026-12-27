package com.example.demo.service;

import com.example.demo.dto.CustomerContactDto;
import com.example.demo.entity.NotificationLog;
import com.example.demo.repository.NotificationLogRepository;
import com.example.demo.time.BusinessTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Sends customer notices (account opened, interest paid, matured, closed early) by email and WhatsApp.
 * Recipients come from the customer's current EMAIL and MOBILE contacts. Each reference is sent once per
 * channel. Mode "console" (the default, see app.mail.mode and app.whatsapp.mode) logs instead of sending.
 */
@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationLogRepository logs;
    private final CustomerContactInfoService contacts;
    private final JavaMailSender mailSender;
    private final WhatsAppGateway whatsApp;
    private final String mailMode;
    private final String mailFrom;

    public NotificationService(NotificationLogRepository logs, CustomerContactInfoService contacts,
                               JavaMailSender mailSender, WhatsAppGateway whatsApp,
                               @Value("${app.mail.mode:console}") String mailMode,
                               @Value("${app.mail.from}") String mailFrom) {
        this.logs = logs;
        this.contacts = contacts;
        this.mailSender = mailSender;
        this.whatsApp = whatsApp;
        this.mailMode = mailMode;
        this.mailFrom = mailFrom;
    }

    /** Sends one notice on every channel the customer has a contact for. Returns the log rows, one per channel. */
    @Transactional
    public List<NotificationLog> notify(String custId, String reference, String subject, String body) {
        List<CustomerContactDto> current = contacts.currentFor(custId, false);
        String email = valueOf(current, "EMAIL");
        String mobile = valueOf(current, "MOBILE");
        List<NotificationLog> out = new ArrayList<>();
        out.add(deliver(custId, reference, "EMAIL", email, subject, body));
        out.add(deliver(custId, reference, "WHATSAPP", mobile, subject, body));
        return out;
    }

    /** Sends one notice by email only (account emails such as the welcome). No email contact: logged, nothing sent. */
    @Transactional
    public NotificationLog notifyByEmail(String custId, String reference, String subject, String body) {
        return deliver(custId, reference, "EMAIL", valueOf(contacts.currentFor(custId, false), "EMAIL"), subject, body);
    }

    private NotificationLog deliver(String custId, String reference, String channel, String recipient,
                                    String subject, String body) {
        String key = reference + "|" + channel;
        return logs.findById(key).orElseGet(() -> {
            LocalDateTime now = BusinessTime.now();
            if (recipient == null) {
                return saveLog(new NotificationLog(key, custId, channel, null, subject, body, "NO_CONTACT",
                        "Customer has no " + (channel.equals("EMAIL") ? "email" : "mobile") + " contact", now));
            }
            try {
                String status;
                if (channel.equals("EMAIL")) {
                    status = sendEmail(recipient, subject, body);
                } else {
                    status = sendWhatsApp(recipient, body);
                }
                return saveLog(new NotificationLog(key, custId, channel, mask(recipient), subject, body, status, null, now));
            } catch (RuntimeException e) {
                log.warn("Notification {} to {} failed: {}", key, mask(recipient), e.getMessage());
                return saveLog(new NotificationLog(key, custId, channel, mask(recipient), subject, body, "FAILED",
                        truncate(e.getMessage()), now));
            }
        });
    }

    private NotificationLog saveLog(NotificationLog row) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        row.setTriggeredBy(auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getName())
                ? auth.getName() : "SYSTEM");
        return logs.save(row);
    }

    private String sendEmail(String to, String subject, String body) {
        if ("console".equalsIgnoreCase(mailMode)) {
            log.warn("DEV MODE (console): email to {} | {}", mask(to), subject);
            return "LOGGED";
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(mailFrom);
        message.setTo(to);
        message.setSubject(subject);
        message.setText(body);
        mailSender.send(message);
        return "SENT";
    }

    private String sendWhatsApp(String to, String body) {
        String digits = to.replaceAll("[^0-9]", "");
        whatsApp.send(digits, body);
        return whatsApp.isConsoleMode() ? "LOGGED" : "SENT";
    }

    private static String valueOf(List<CustomerContactDto> list, String type) {
        return list.stream()
                .filter(c -> type.equals(c.getClassificationValue()) && c.getValue() != null && !c.getValue().isBlank())
                .map(CustomerContactDto::getValue)
                .findFirst()
                .orElse(null);
    }

    /** Keeps the recipient out of the log in plain text: first two characters and the domain, or the last four digits. */
    static String mask(String value) {
        if (value == null) {
            return null;
        }
        int at = value.indexOf('@');
        if (at > 0) {
            return value.substring(0, Math.min(2, at)) + "***" + value.substring(at);
        }
        return value.length() <= 4 ? "****" : "****" + value.substring(value.length() - 4);
    }

    private static String truncate(String text) {
        if (text == null) {
            return null;
        }
        return text.length() > 500 ? text.substring(0, 500) : text;
    }
}

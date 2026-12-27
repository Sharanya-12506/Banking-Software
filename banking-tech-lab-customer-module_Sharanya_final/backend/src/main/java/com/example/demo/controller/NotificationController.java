package com.example.demo.controller;

import com.example.demo.exception.InvalidCredentialsException;
import com.example.demo.security.InternalKey;
import com.example.demo.service.NotificationService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Internal: other modules (the FD service) ask for customer notices here, with X-Internal-Key.
 * Permitted without a login in SecurityConfig; the key check is what protects it.
 */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    public record NotifyRequest(String custId, String reference, String subject, String body) {
    }

    public record NotifyResult(String channel, String status) {
    }

    private final NotificationService notifications;
    private final String internalKey;

    public NotificationController(NotificationService notifications, @Value("${app.internal.key:}") String internalKey) {
        this.notifications = notifications;
        this.internalKey = internalKey;
    }

    @PostMapping
    public List<NotifyResult> notify(@RequestHeader(value = "X-Internal-Key", required = false) String presented,
                                     @RequestBody NotifyRequest request) {
        if (!InternalKey.matches(internalKey, presented)) {
            throw new InvalidCredentialsException("Invalid internal key.");
        }
        if (request == null || request.custId() == null || request.reference() == null || request.subject() == null) {
            throw new IllegalArgumentException("custId, reference and subject are required.");
        }
        return notifications.notify(request.custId(), request.reference(), request.subject(),
                        request.body() == null ? "" : request.body())
                .stream()
                .map(log -> new NotifyResult(log.getChannel(), log.getStatus()))
                .toList();
    }
}

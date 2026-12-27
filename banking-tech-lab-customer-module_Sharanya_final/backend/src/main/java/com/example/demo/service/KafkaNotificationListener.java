package com.example.demo.service;

import com.example.demo.dto.NotificationEvent;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Reads customer notices from the fd.notifications topic and sends them through NotificationService.
 * A message that keeps failing is retried, then moved to fd.notifications.DLT (see KafkaErrorConfig).
 * The notice log de-duplicates by reference, so a redelivered message is harmless.
 */
@Component
@ConditionalOnProperty(name = "app.kafka.consumer.enabled", havingValue = "true", matchIfMissing = true)
public class KafkaNotificationListener {

    private final NotificationService notifications;

    public KafkaNotificationListener(NotificationService notifications) {
        this.notifications = notifications;
    }

    @KafkaListener(topics = "${app.kafka.notifications.topic:fd.notifications}")
    public void onNotification(NotificationEvent event) {
        notifications.notify(event.custId(), event.reference(), event.subject(),
                event.body() == null ? "" : event.body());
    }
}

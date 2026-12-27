package com.banklab.fdservice.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Map;

/**
 * Sends a customer notice (email and WhatsApp) for a money operation. With the default "kafka" transport the notice
 * is published to the fd.notifications topic, and the customer service sends it when it reads the message. With
 * "http" it calls the customer service directly. Either way a notice never fails the operation it describes.
 * The reference makes a repeated notice a no-op on the customer side.
 */
@Component
public class NotificationClient {

    private static final Logger log = LoggerFactory.getLogger(NotificationClient.class);

    private final RestClient restClient;
    private final KafkaTemplate<String, Object> kafka;
    private final String internalKey;
    private final boolean enabled;
    private final String transport;
    private final String topic;

    public NotificationClient(@Value("${fd.clients.customer.base-url:http://localhost:8080}") String baseUrl,
                              KafkaTemplate<String, Object> kafka,
                              @Value("${fd.clients.savings.internal-key:}") String internalKey,
                              @Value("${fd.clients.notifications.enabled:true}") boolean enabled,
                              @Value("${fd.notifications.transport:kafka}") String transport,
                              @Value("${fd.notifications.topic:fd.notifications}") String topic) {
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(new SimpleClientHttpRequestFactory())
                .build();
        this.kafka = kafka;
        this.internalKey = internalKey;
        this.enabled = enabled;
        this.transport = transport;
        this.topic = topic;
    }

    public void notifySafely(String custId, String reference, String subject, String body) {
        if (!enabled) {
            return;
        }
        if ("http".equalsIgnoreCase(transport)) {
            sendOverHttp(custId, reference, subject, body);
        } else {
            publish(new NotificationEvent(custId, reference, subject, body));
        }
    }

    private void publish(NotificationEvent event) {
        kafka.send(topic, event.reference(), event).whenComplete((result, error) -> {
            if (error != null) {
                log.warn("Notification {} for customer {} was not published: {}", event.reference(), event.custId(),
                        error.getMessage());
            }
        });
    }

    private void sendOverHttp(String custId, String reference, String subject, String body) {
        try {
            restClient.post()
                    .uri("/api/notifications")
                    .header("X-Internal-Key", internalKey)
                    .body(Map.of("custId", custId, "reference", reference, "subject", subject, "body", body))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException e) {
            log.warn("Notification {} for customer {} was not sent: {}", reference, custId, e.getMessage());
        }
    }
}

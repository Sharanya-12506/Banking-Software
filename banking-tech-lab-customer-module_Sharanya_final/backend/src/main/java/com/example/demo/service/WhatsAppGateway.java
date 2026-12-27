package com.example.demo.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Map;

/**
 * Sends WhatsApp messages through the WhatsApp Cloud API. Mode "console" (the default) only logs the
 * message, like the email code does. Real sends need WHATSAPP_MODE=cloud, a phone number ID and an access
 * token from Meta. Outside the 24-hour customer-service window Meta only accepts approved message templates,
 * so a production notice has to be a template.
 */
@Component
public class WhatsAppGateway {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppGateway.class);

    private final String mode;
    private final String phoneNumberId;
    private final String token;
    private final RestClient restClient = RestClient.create("https://graph.facebook.com/v19.0");

    public WhatsAppGateway(@Value("${app.whatsapp.mode:console}") String mode,
                           @Value("${app.whatsapp.phone-number-id:}") String phoneNumberId,
                           @Value("${app.whatsapp.token:}") String token) {
        this.mode = mode;
        this.phoneNumberId = phoneNumberId;
        this.token = token;
    }

    public boolean isConsoleMode() {
        return "console".equalsIgnoreCase(mode);
    }

    public void send(String toDigits, String text) {
        if (isConsoleMode()) {
            log.warn("DEV MODE (console): WhatsApp to ****{} : {}", last4(toDigits), text);
            return;
        }
        restClient.post()
                .uri("/{id}/messages", phoneNumberId)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("messaging_product", "whatsapp", "to", toDigits,
                        "type", "text", "text", Map.of("body", text)))
                .retrieve()
                .toBodilessEntity();
    }

    private static String last4(String value) {
        return value == null || value.length() <= 4 ? "" : value.substring(value.length() - 4);
    }
}

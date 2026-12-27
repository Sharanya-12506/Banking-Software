package com.example.demo.dto;

/** One customer notice as published by the FD service on the fd.notifications topic. */
public record NotificationEvent(String custId, String reference, String subject, String body) {
}

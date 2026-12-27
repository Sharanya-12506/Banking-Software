package com.banklab.fdservice.client;

/** One customer notice on the fd.notifications topic. The reference is also the message key. */
public record NotificationEvent(String custId, String reference, String subject, String body) {
}

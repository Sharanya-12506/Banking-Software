package com.example.demo.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Account emails to a customer: the welcome when a bank officer or admin creates them, and a short notice when their
 * status becomes ACTIVE, SUSPENDED or CLOSED. Sent only once the change is saved (after the transaction commits),
 * on a background thread, so the officer's screen is never slowed down or shown an error; a failed send is only
 * logged. No password or sensitive detail is ever included. Switch off with app.customer-emails.enabled=false.
 */
@Component
public class CustomerEmails {

    private static final Logger log = LoggerFactory.getLogger(CustomerEmails.class);

    /** What happened to the customer; published inside the saving transaction. */
    public record Event(String custId, String fullName, String kind) {
    }

    public static final String WELCOME = "WELCOME";

    private final ApplicationEventPublisher events;
    private final NotificationService notifications;
    /** Two background threads are plenty for account emails; daemon so they never hold up shutdown. */
    private final java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "customer-emails");
        t.setDaemon(true);
        return t;
    });
    private final boolean enabled;
    private final String portalUrl;

    public CustomerEmails(ApplicationEventPublisher events, NotificationService notifications,
                          @Value("${app.customer-emails.enabled:true}") boolean enabled,
                          @Value("${app.portal-url:http://localhost:4200}") String portalUrl) {
        this.events = events;
        this.notifications = notifications;
        this.enabled = enabled;
        this.portalUrl = portalUrl;
    }

    public void welcome(String custId, String fullName) {
        events.publishEvent(new Event(custId, fullName, WELCOME));
    }

    /** {@code status}: the new status (only ACTIVE, SUSPENDED and CLOSED send anything). */
    public void statusChanged(String custId, String fullName, String status) {
        events.publishEvent(new Event(custId, fullName, status));
    }

    @TransactionalEventListener
    public void afterCommit(Event event) {
        if (!enabled) {
            return;
        }
        String[] mail = compose(event);
        if (mail == null) {
            return;
        }
        // each status change is its own notice; the welcome goes once
        String reference = WELCOME.equals(event.kind()) ? "WELCOME-" + event.custId()
                : "STATUS-" + event.custId() + "-" + event.kind() + "-" + System.currentTimeMillis();
        executor.execute(() -> {
            try {
                notifications.notifyByEmail(event.custId(), reference, mail[0], mail[1]);
            } catch (RuntimeException e) {
                log.warn("Account email {} for {} failed: {}", reference, event.custId(), e.getMessage());
            }
        });
    }

    /** Subject and body, or null when this kind sends nothing. */
    String[] compose(Event event) {
        String hello = "Dear " + (event.fullName() == null || event.fullName().isBlank() ? "customer" : event.fullName().trim()) + ",\n\n";
        String sign = "\n\nManiVault Banking";
        return switch (event.kind()) {
            case WELCOME -> new String[]{"Welcome to ManiVault Banking", hello
                    + "Welcome to ManiVault Banking! Your Customer ID is " + event.custId() + ". Register on the ManiVault"
                    + " website using the same email and mobile number provided to the bank to access online banking"
                    + " services.\n\n" + portalUrl + sign};
            case CustomerService.STATUS_ACTIVE -> new String[]{"Your ManiVault account is now active", hello
                    + "Good news! Your ManiVault account is now active. You can sign in and start using our banking"
                    + " services on the ManiVault website.\n\n" + portalUrl + sign};
            case "SUSPENDED" -> new String[]{"Your ManiVault account has been suspended", hello
                    + "Your ManiVault account (customer ID " + event.custId() + ") has been suspended. If you have any"
                    + " questions, please contact your branch." + sign};
            case "CLOSED" -> new String[]{"Your ManiVault account has been closed", hello
                    + "Your ManiVault account (customer ID " + event.custId() + ") has been closed. If you have any"
                    + " questions, please contact your branch." + sign};
            default -> null;
        };
    }
}

package com.example.demo.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.ArgumentMatchers.any;

/** The account emails' wording, and that they can be switched off. */
class CustomerEmailsTest {

    private final NotificationService notifications = mock(NotificationService.class);
    private final CustomerEmails emails = new CustomerEmails(event -> { }, notifications, true, "https://portal.example");

    @Test
    void welcomeNamesTheCustomerGivesTheCustomerIdAndLinkAndNoSecrets() {
        String[] mail = emails.compose(new CustomerEmails.Event("CUST00000042", "Asha Rao", CustomerEmails.WELCOME));
        assertEquals("Welcome to ManiVault Banking", mail[0]);
        assertTrue(mail[1].startsWith("Dear Asha Rao,"));
        assertTrue(mail[1].contains("Welcome to ManiVault Banking! Your Customer ID is CUST00000042. Register on the ManiVault"
                + " website using the same email and mobile number provided to the bank to access online banking services"));
        assertTrue(mail[1].contains("https://portal.example"));
        assertFalse(mail[1].toLowerCase().contains("password"));
    }

    @Test
    void activeSuspendedAndClosedEachHaveANoticeOtherStatusesNone() {
        assertTrue(emails.compose(new CustomerEmails.Event("C1", "A", "ACTIVE"))[1].contains("Good news! Your ManiVault account is now"
                + " active. You can sign in and start using our banking services on the ManiVault website"));
        assertTrue(emails.compose(new CustomerEmails.Event("C1", "A", "SUSPENDED"))[0].contains("suspended"));
        assertTrue(emails.compose(new CustomerEmails.Event("C1", "A", "CLOSED"))[0].contains("closed"));
        assertNull(emails.compose(new CustomerEmails.Event("C1", "A", "PENDING")));
    }

    @Test
    void switchedOffSendsNothing() {
        CustomerEmails off = new CustomerEmails(event -> { }, notifications, false, "https://portal.example");
        off.afterCommit(new CustomerEmails.Event("C1", "A", CustomerEmails.WELCOME));
        verify(notifications, never()).notifyByEmail(any(), any(), any(), any());
    }
}

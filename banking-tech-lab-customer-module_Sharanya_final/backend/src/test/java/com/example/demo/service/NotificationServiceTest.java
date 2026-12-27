package com.example.demo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.example.demo.dto.CustomerContactDto;
import com.example.demo.entity.NotificationLog;
import com.example.demo.repository.NotificationLogRepository;
import org.springframework.mail.javamail.JavaMailSender;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock
    private NotificationLogRepository logs;
    @Mock
    private CustomerContactInfoService contacts;
    @Mock
    private JavaMailSender mailSender;

    private NotificationService service;

    @BeforeEach
    void setUp() {
        // Console mode for both channels: nothing is sent, the log row records what would have been sent.
        service = new NotificationService(logs, contacts, mailSender,
                new WhatsAppGateway("console", "", ""), "console", "bank@example.com");
        lenient().when(logs.findById(any())).thenReturn(Optional.empty());
        lenient().when(logs.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private static CustomerContactDto contact(String type, String value) {
        CustomerContactDto dto = new CustomerContactDto();
        dto.setClassificationValue(type);
        dto.setValue(value);
        return dto;
    }

    @Test
    void a_notice_goes_to_both_channels_and_is_logged_as_logged_in_console_mode() {
        when(contacts.currentFor("CUST00000001", false))
                .thenReturn(List.of(contact("EMAIL", "asha@example.com"), contact("MOBILE", "+919876543210")));

        List<NotificationLog> rows = service.notify("CUST00000001", "FDOPEN-1", "Opened", "Body");

        assertThat(rows).extracting(NotificationLog::getChannel).containsExactly("EMAIL", "WHATSAPP");
        assertThat(rows).extracting(NotificationLog::getStatus).containsOnly("LOGGED");
        verify(mailSender, never()).send(any(org.springframework.mail.SimpleMailMessage.class));
    }

    @Test
    void the_recipient_is_stored_masked_not_in_plain_text() {
        when(contacts.currentFor("CUST00000001", false))
                .thenReturn(List.of(contact("EMAIL", "asha@example.com"), contact("MOBILE", "+919876543210")));

        List<NotificationLog> rows = service.notify("CUST00000001", "FDOPEN-2", "Opened", "Body");

        assertThat(rows.get(0).getRecipient()).isEqualTo("as***@example.com");
        assertThat(rows.get(1).getRecipient()).isEqualTo("****3210");
    }

    @Test
    void a_reference_already_sent_on_a_channel_is_not_sent_again() {
        NotificationLog already = new NotificationLog("FDMATN-9|EMAIL", "CUST00000001", "EMAIL", "as***@example.com",
                "Matured", "Body", "LOGGED", null, java.time.LocalDateTime.now());
        when(logs.findById("FDMATN-9|EMAIL")).thenReturn(Optional.of(already));
        when(contacts.currentFor("CUST00000001", false)).thenReturn(List.of(contact("EMAIL", "asha@example.com")));

        List<NotificationLog> rows = service.notify("CUST00000001", "FDMATN-9", "Matured", "Body");

        assertThat(rows.get(0)).isSameAs(already);
    }

    @Test
    void a_customer_with_no_email_gets_a_no_contact_row_instead_of_a_failure() {
        when(contacts.currentFor("CUST00000002", false)).thenReturn(List.of(contact("MOBILE", "+919812345678")));

        List<NotificationLog> rows = service.notify("CUST00000002", "FDOPEN-3", "Opened", "Body");

        assertThat(rows.get(0).getChannel()).isEqualTo("EMAIL");
        assertThat(rows.get(0).getStatus()).isEqualTo("NO_CONTACT");
        assertThat(rows.get(1).getStatus()).isEqualTo("LOGGED");
    }
}

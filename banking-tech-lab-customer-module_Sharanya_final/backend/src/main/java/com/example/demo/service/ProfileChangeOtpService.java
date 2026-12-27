package com.example.demo.service;

import com.example.demo.dto.ChangeOtpResponse;
import com.example.demo.entity.ProfileChangeOtp;
import com.example.demo.exception.ChangeOtpRequiredException;
import com.example.demo.exception.ConflictException;
import com.example.demo.exception.EmailDeliveryException;
import com.example.demo.exception.TooManyAttemptsException;
import com.example.demo.repository.ProfileChangeOtpRepository;
import com.example.demo.util.PiiMasker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;

/**
 * OTP confirmation for changing a customer's names, contacts, addresses and KYC documents, whoever makes the change
 * (the customer, a bank officer or an admin). The code goes to the customer's registered email; when the change sets
 * a new email address, it goes to that new address instead. Registration and onboarding do not use this.
 *
 * Flow: send -> verify (returns a change token) -> the change request carries the token in X-Change-Token ->
 * the controller calls require() before saving and consume() after, so a failed save keeps the token usable.
 */
@Service
public class ProfileChangeOtpService {
    public static final String TOKEN_HEADER = "X-Change-Token";

    private static final Logger LOGGER = LoggerFactory.getLogger(ProfileChangeOtpService.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MAX_ATTEMPTS = 5;
    private static final int OTP_TTL_MINUTES = 10;
    private static final int RESEND_WAIT_SECONDS = 60;

    private final ProfileChangeOtpRepository otpRepository;
    private final CustomerAccessService access;
    private final CustomerContactInfoService contacts;
    private final JavaMailSender mailSender;
    private final PasswordEncoder passwordEncoder;
    private final String fromAddress;
    private final String smtpHost;
    private final String smtpUsername;
    private final String smtpPassword;

    public ProfileChangeOtpService(ProfileChangeOtpRepository otpRepository, CustomerAccessService access,
                                   CustomerContactInfoService contacts, JavaMailSender mailSender,
                                   PasswordEncoder passwordEncoder,
                                   @Value("${app.mail.from:no-reply@localhost}") String fromAddress,
                                   @Value("${spring.mail.host:}") String smtpHost,
                                   @Value("${spring.mail.username:}") String smtpUsername,
                                   @Value("${spring.mail.password:}") String smtpPassword) {
        this.otpRepository = otpRepository;
        this.access = access;
        this.contacts = contacts;
        this.mailSender = mailSender;
        this.passwordEncoder = passwordEncoder;
        this.fromAddress = fromAddress;
        this.smtpHost = smtpHost;
        this.smtpUsername = smtpUsername;
        this.smtpPassword = smtpPassword;
    }

    /** Emails a code: to {@code newEmail} when the change sets that address, otherwise to the registered email. */
    @Transactional
    public ChangeOtpResponse send(String custId, String newEmail) {
        access.requireAccess(custId);
        boolean emailChange = newEmail != null && !newEmail.isBlank();
        String target = emailChange ? normalize(newEmail) : registeredEmail(custId).orElseThrow(() -> new ConflictException(
                "This customer has no registered email address. Add an email address first; its code goes to the new address.",
                "NO_REGISTERED_EMAIL"));
        ensureEmailDeliveryConfigured();

        LocalDateTime now = LocalDateTime.now();
        ProfileChangeOtp record = otpRepository.findById(custId).orElseGet(ProfileChangeOtp::new);
        // The wait stops repeat mails to one inbox; switching to a code for a new email address is not a resend.
        if (target.equals(record.getTargetEmail()) && record.getLastSentAt() != null
                && record.getLastSentAt().plusSeconds(RESEND_WAIT_SECONDS).isAfter(now)) {
            throw new TooManyAttemptsException("Wait one minute before requesting another code.");
        }

        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        String who = access.isStaff() ? "A ManiVault bank officer is updating" : "You are updating";
        String what = emailChange ? "set this as the email address for customer " + custId
                : "change the details of customer " + custId;
        deliver(target, "Confirm the change to your ManiVault details",
                who + " your customer details. Your code to " + what + " is " + code
                        + ". It expires in " + OTP_TTL_MINUTES + " minutes. If you did not expect this, do not share the code"
                        + " and contact your branch.");

        record.setCustId(custId);
        record.setPurpose(emailChange ? ProfileChangeOtp.EMAIL_CHANGE : ProfileChangeOtp.GENERAL);
        record.setTargetEmail(target);
        record.setCodeHash(passwordEncoder.encode(code));
        record.setChangeTokenHash(null);
        record.setExpiresAt(now.plusMinutes(OTP_TTL_MINUTES));
        record.setLastSentAt(now);
        record.setAttempts(0);
        record.setRequestedBy(access.actor());
        otpRepository.save(record);
        return new ChangeOtpResponse(PiiMasker.maskContact(target), OTP_TTL_MINUTES * 60, null);
    }

    /** Checks the emailed code and returns a single-use change token, valid for the rest of the OTP's lifetime. */
    @Transactional(noRollbackFor = IllegalArgumentException.class)
    public ChangeOtpResponse verify(String custId, String code) {
        access.requireAccess(custId);
        ProfileChangeOtp record = otpRepository.findById(custId).orElseThrow(ProfileChangeOtpService::invalidCode);
        LocalDateTime now = LocalDateTime.now();
        if (record.getExpiresAt().isBefore(now)) {
            otpRepository.delete(record);
            throw invalidCode();
        }
        if (record.getAttempts() >= MAX_ATTEMPTS) {
            throw new TooManyAttemptsException("Too many incorrect codes. Request a new code.");
        }
        if (code == null || !code.matches("\\d{6}") || !passwordEncoder.matches(code, record.getCodeHash())) {
            record.setAttempts(record.getAttempts() + 1);
            otpRepository.save(record);
            throw invalidCode();
        }

        byte[] tokenBytes = new byte[32];
        RANDOM.nextBytes(tokenBytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
        record.setChangeTokenHash(passwordEncoder.encode(token));
        otpRepository.save(record);
        return new ChangeOtpResponse(PiiMasker.maskContact(record.getTargetEmail()), null, token);
    }

    /**
     * Rejects the change unless {@code token} is this customer's verified change token. A change that sets a new email
     * ({@code newEmail} not null) needs a token for exactly that address; any other change needs one sent to the
     * registered email. Does not use the token up: call {@link #consume} once the change is saved.
     */
    @Transactional(readOnly = true)
    public void require(String custId, String token, String newEmail) {
        ProfileChangeOtp record = otpRepository.findById(custId).orElse(null);
        if (record == null || record.getChangeTokenHash() == null || record.getExpiresAt().isBefore(LocalDateTime.now())
                || token == null || !passwordEncoder.matches(token, record.getChangeTokenHash())) {
            throw new ChangeOtpRequiredException("Confirm this change with the code sent to the registered email address.");
        }
        if (newEmail != null) {
            if (!ProfileChangeOtp.EMAIL_CHANGE.equals(record.getPurpose()) || !record.getTargetEmail().equals(normalize(newEmail))) {
                throw new ChangeOtpRequiredException("Confirm the new email address with the code sent to that address.");
            }
        } else if (!ProfileChangeOtp.GENERAL.equals(record.getPurpose())) {
            throw new ChangeOtpRequiredException("That code only confirms a new email address. Request a code for this change.");
        }
    }

    /** Uses up the customer's change token after a successful change. */
    @Transactional
    public void consume(String custId) {
        otpRepository.findById(custId).ifPresent(otpRepository::delete);
    }

    private Optional<String> registeredEmail(String custId) {
        return contacts.currentFor(custId, false).stream()
                .filter(c -> "EMAIL".equals(c.getClassificationValue()) && c.getValue() != null && !c.getValue().isBlank())
                .map(c -> c.getValue().trim())
                .findFirst();
    }

    private void deliver(String to, String subject, String text) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromAddress);
        message.setTo(to);
        message.setSubject(subject);
        message.setText(text);
        try {
            mailSender.send(message);
        } catch (RuntimeException ex) {
            Throwable cause = ex;
            while (cause.getCause() != null) cause = cause.getCause();
            String detail = cause.getMessage() == null ? "no diagnostic message" : cause.getMessage();
            detail = detail.replaceAll("(?i)[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}", "[email]");
            LOGGER.warn("Change OTP SMTP delivery failed ({}): {}", cause.getClass().getSimpleName(), detail);
            throw new EmailDeliveryException("Could not send the confirmation email. Check the SMTP settings and retry.", ex);
        }
    }

    private void ensureEmailDeliveryConfigured() {
        if (isBlank(smtpHost) || isBlank(smtpUsername) || isBlank(smtpPassword) || isBlank(fromAddress)) {
            throw new EmailDeliveryException("Email delivery is not configured. Set SMTP_HOST, SMTP_USERNAME, SMTP_PASSWORD (a Gmail App Password), and SMTP_FROM, then retry.");
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String normalize(String email) {
        if (email == null || email.isBlank()) throw new IllegalArgumentException("Email is required.");
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static IllegalArgumentException invalidCode() {
        return new IllegalArgumentException("The code is invalid or expired.");
    }
}

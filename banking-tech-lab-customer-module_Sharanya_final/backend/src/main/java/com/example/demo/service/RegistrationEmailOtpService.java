package com.example.demo.service;

import com.example.demo.entity.RegistrationEmailOtp;
import com.example.demo.exception.EmailDeliveryException;
import com.example.demo.exception.OtpException;
import com.example.demo.repository.RegistrationEmailOtpRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;

@Service
public class RegistrationEmailOtpService {
    private static final Logger LOGGER = LoggerFactory.getLogger(RegistrationEmailOtpService.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MAX_ATTEMPTS = 5;
    private static final int OTP_TTL_MINUTES = 10;
    private static final int RESEND_WAIT_SECONDS = 60;

    private final RegistrationEmailOtpRepository otpRepository;
    private final JavaMailSender mailSender;
    private final PasswordEncoder passwordEncoder;
    private final String fromAddress;
    private final String smtpHost;
    private final String smtpUsername;
    private final String smtpPassword;

    public RegistrationEmailOtpService(RegistrationEmailOtpRepository otpRepository, JavaMailSender mailSender,
                                       PasswordEncoder passwordEncoder,
                                       @Value("${app.mail.from:no-reply@localhost}") String fromAddress,
                                       @Value("${spring.mail.host:}") String smtpHost,
                                       @Value("${spring.mail.username:}") String smtpUsername,
                                       @Value("${spring.mail.password:}") String smtpPassword) {
        this.otpRepository = otpRepository;
        this.mailSender = mailSender;
        this.passwordEncoder = passwordEncoder;
        this.fromAddress = fromAddress;
        this.smtpHost = smtpHost;
        this.smtpUsername = smtpUsername;
        this.smtpPassword = smtpPassword;
    }

    @Transactional
    public void sendCode(String rawEmail) {
        String email = normalize(rawEmail);
        ensureEmailDeliveryConfigured();
        LocalDateTime now = LocalDateTime.now();
        RegistrationEmailOtp record = otpRepository.findById(email).orElseGet(RegistrationEmailOtp::new);
        if (record.getLastSentAt() != null && record.getLastSentAt().plusSeconds(RESEND_WAIT_SECONDS).isAfter(now)) {
            throw OtpException.resendWait();
        }

        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromAddress);
        message.setTo(email);
        message.setSubject("Verify your email address");
        message.setText("Your email verification code is " + code + ". It expires in 10 minutes. If you did not request this, ignore this email.");
        try {
            mailSender.send(message);
        } catch (RuntimeException ex) {
            Throwable cause = ex;
            while (cause.getCause() != null) cause = cause.getCause();
            String detail = cause.getMessage() == null ? "no diagnostic message" : cause.getMessage();
            detail = detail.replaceAll("(?i)[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}", "[email]");
            LOGGER.warn("Registration OTP SMTP delivery failed ({}): {}", cause.getClass().getSimpleName(), detail);
            throw new EmailDeliveryException("Could not send the verification email. Check the SMTP settings and retry.", ex);
        }

        record.setEmail(email);
        record.setCodeHash(passwordEncoder.encode(code));
        record.setVerificationTokenHash(null);
        record.setExpiresAt(now.plusMinutes(OTP_TTL_MINUTES));
        record.setLastSentAt(now);
        record.setAttempts(0);
        otpRepository.save(record);
    }

    @Transactional(noRollbackFor = {IllegalArgumentException.class, OtpException.class})
    public String verifyCode(String rawEmail, String code) {
        String email = normalize(rawEmail);
        RegistrationEmailOtp record = otpRepository.findById(email)
                .orElseThrow(() -> invalidCode());
        LocalDateTime now = LocalDateTime.now();
        if (record.getExpiresAt().isBefore(now)) {
            otpRepository.delete(record);
            throw OtpException.expired();
        }
        if (record.getAttempts() >= MAX_ATTEMPTS) {
            throw OtpException.tooManyAttempts();
        }
        if (code == null || !code.matches("\\d{6}") || !passwordEncoder.matches(code, record.getCodeHash())) {
            record.setAttempts(record.getAttempts() + 1);
            otpRepository.save(record);
            throw invalidCode();
        }

        byte[] tokenBytes = new byte[32];
        RANDOM.nextBytes(tokenBytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
        record.setVerificationTokenHash(passwordEncoder.encode(token));
        record.setExpiresAt(now.plusMinutes(OTP_TTL_MINUTES));
        otpRepository.save(record);
        return token;
    }

    @Transactional
    public void consumeVerificationToken(String rawEmail, String token) {
        String email = normalize(rawEmail);
        RegistrationEmailOtp record = otpRepository.findById(email)
                .orElseThrow(() -> new IllegalArgumentException("Verify this email address before registering."));
        if (record.getVerificationTokenHash() == null || record.getExpiresAt().isBefore(LocalDateTime.now())
                || token == null || !passwordEncoder.matches(token, record.getVerificationTokenHash())) {
            throw new IllegalArgumentException("Email verification expired. Send and verify a new code.");
        }
        otpRepository.delete(record);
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
        return email.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private static OtpException invalidCode() {
        return OtpException.invalid();
    }
}

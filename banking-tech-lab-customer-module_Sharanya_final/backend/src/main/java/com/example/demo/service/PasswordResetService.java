package com.example.demo.service;

import com.example.demo.entity.AuthUser;
import com.example.demo.entity.AuditEntityListener;
import com.example.demo.entity.PasswordResetOtp;
import com.example.demo.exception.EmailDeliveryException;
import com.example.demo.exception.OtpException;
import com.example.demo.repository.AuthUserRepository;
import com.example.demo.repository.PasswordResetOtpRepository;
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
 * "Forgot password": a 6-digit code emailed to the account's address, then a new password. Every request gets the
 * same answer whether or not an account exists, so nobody can find out who is registered. A code works once, for
 * 10 minutes and 5 tries; codes can be asked for once a minute and 5 times an hour per email address. After the
 * reset the sign-in lockout is cleared and the owner gets a "password changed" email. Not signed in automatically.
 */
@Service
public class PasswordResetService {

    private static final Logger LOGGER = LoggerFactory.getLogger(PasswordResetService.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MAX_ATTEMPTS = 5;
    private static final int OTP_TTL_MINUTES = 10;
    private static final int RESEND_WAIT_SECONDS = 60;
    private static final int MAX_SENDS_PER_HOUR = 5;

    private final PasswordResetOtpRepository otps;
    private final AuthUserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JavaMailSender mailSender;
    private final AuthService authService;
    private final AuthUserHistoryService authUserHistory;
    private final String fromAddress;
    private final String smtpHost;
    private final String smtpUsername;
    private final String smtpPassword;

    public PasswordResetService(PasswordResetOtpRepository otps, AuthUserRepository users, PasswordEncoder passwordEncoder,
                                JavaMailSender mailSender, AuthService authService, AuthUserHistoryService authUserHistory,
                                @Value("${app.mail.from:no-reply@localhost}") String fromAddress,
                                @Value("${spring.mail.host:}") String smtpHost,
                                @Value("${spring.mail.username:}") String smtpUsername,
                                @Value("${spring.mail.password:}") String smtpPassword) {
        this.otps = otps;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.mailSender = mailSender;
        this.authService = authService;
        this.authUserHistory = authUserHistory;
        this.fromAddress = fromAddress;
        this.smtpHost = smtpHost;
        this.smtpUsername = smtpUsername;
        this.smtpPassword = smtpPassword;
    }

    /** POST /api/auth/password-reset/send: emails a code if an active account has this address; answers the same either way. */
    @Transactional
    public void sendCode(String rawEmail) {
        String email = normalize(rawEmail);
        if (blank(smtpHost) || blank(smtpUsername) || blank(smtpPassword) || blank(fromAddress)) {
            throw new EmailDeliveryException("Email delivery is not configured, so a reset code can't be sent. Ask your branch for help.");
        }
        LocalDateTime now = LocalDateTime.now();
        PasswordResetOtp record = otps.findById(email).orElseGet(() -> {
            PasswordResetOtp fresh = new PasswordResetOtp();
            fresh.setEmail(email);
            fresh.setWindowStart(now);
            return fresh;
        });
        if (record.getLastSentAt() != null && record.getLastSentAt().plusSeconds(RESEND_WAIT_SECONDS).isAfter(now)) {
            throw OtpException.resendWait();
        }
        if (record.getWindowStart() == null || record.getWindowStart().plusHours(1).isBefore(now)) {
            record.setWindowStart(now);
            record.setSendCount(0);
        }
        if (record.getSendCount() >= MAX_SENDS_PER_HOUR) {
            throw OtpException.tooManyRequests();
        }
        record.setSendCount(record.getSendCount() + 1);
        record.setLastSentAt(now);
        record.setAttempts(0);
        record.setResetTokenHash(null);
        Optional<AuthUser> account = activeAccount(email);
        if (account.isPresent()) {
            String code = String.format("%06d", RANDOM.nextInt(1_000_000));
            record.setUsrId(account.get().getUsrId());
            record.setCodeHash(passwordEncoder.encode(code));
            record.setExpiresAt(now.plusMinutes(OTP_TTL_MINUTES));
            send(email, "Reset your ManiVault password", "Your password reset code is " + code
                    + ". It expires in 10 minutes. If you did not ask to reset your password, ignore this email:"
                    + " your password stays the same.");
        } else {
            record.setUsrId(null);
            record.setCodeHash(null);
            record.setExpiresAt(null);
        }
        otps.save(record);
    }

    /** POST /api/auth/password-reset/verify: checks the code and returns a one-time token for choosing the new password. */
    @Transactional(noRollbackFor = OtpException.class)
    public String verifyCode(String rawEmail, String code) {
        PasswordResetOtp record = otps.findById(normalize(rawEmail)).orElseThrow(OtpException::invalid);
        if (record.getUsrId() == null || record.getCodeHash() == null) {
            throw OtpException.invalid();
        }
        LocalDateTime now = LocalDateTime.now();
        if (record.getExpiresAt() == null || record.getExpiresAt().isBefore(now)) {
            record.setCodeHash(null);
            otps.save(record);
            throw OtpException.expired();
        }
        if (record.getAttempts() >= MAX_ATTEMPTS) {
            throw OtpException.tooManyAttempts();
        }
        if (code == null || !code.matches("\\d{6}") || !passwordEncoder.matches(code, record.getCodeHash())) {
            record.setAttempts(record.getAttempts() + 1);
            otps.save(record);
            throw record.getAttempts() >= MAX_ATTEMPTS ? OtpException.tooManyAttempts() : OtpException.invalid();
        }
        byte[] tokenBytes = new byte[32];
        RANDOM.nextBytes(tokenBytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
        record.setCodeHash(null); // the code works once
        record.setResetTokenHash(passwordEncoder.encode(token));
        record.setExpiresAt(now.plusMinutes(OTP_TTL_MINUTES));
        otps.save(record);
        return token;
    }

    /** POST /api/auth/password-reset/complete: sets the new password. The token from verifyCode works once. */
    @Transactional
    public void resetPassword(String rawEmail, String token, String newPassword) {
        PasswordResetOtp record = otps.findById(normalize(rawEmail)).orElseThrow(OtpException::expired);
        if (record.getResetTokenHash() == null || record.getExpiresAt() == null
                || record.getExpiresAt().isBefore(LocalDateTime.now())
                || token == null || !passwordEncoder.matches(token, record.getResetTokenHash())) {
            throw OtpException.expired();
        }
        AuthUser user = users.findById(record.getUsrId())
                .filter(u -> "ACTIVE".equalsIgnoreCase(u.getUsrSts() == null ? "ACTIVE" : u.getUsrSts().trim()))
                .orElseThrow(OtpException::expired);
        user.setUsrPasswordHash(passwordEncoder.encode(newPassword));
        user.setUsrCrudVal("U");
        AuditEntityListener.stampNow(user, null, "U");
        users.save(user);
        authUserHistory.record(user);
        record.setResetTokenHash(null);
        record.setExpiresAt(null);
        otps.save(record);
        authService.clearLoginLockout(user);
        try {
            send(user.getUsrEmail(), "Your ManiVault password was changed",
                    "The password for your ManiVault login " + user.getUsrUsername() + " was just changed."
                            + " If this wasn't you, contact your branch straight away.");
        } catch (RuntimeException e) {
            LOGGER.warn("Password-changed email to login {} could not be sent: {}", user.getUsrId(), e.getMessage());
        }
    }

    /** The ACTIVE login registered with this email, if exactly one. */
    private Optional<AuthUser> activeAccount(String email) {
        var matches = users.findByUsrEmailIgnoreCase(email).stream()
                .filter(u -> u.getUsrSts() == null || "ACTIVE".equalsIgnoreCase(u.getUsrSts().trim()))
                .toList();
        return matches.size() == 1 ? Optional.of(matches.get(0)) : Optional.empty();
    }

    private void send(String to, String subject, String text) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromAddress);
        message.setTo(to);
        message.setSubject(subject);
        message.setText(text);
        try {
            mailSender.send(message);
        } catch (RuntimeException ex) {
            // the screen still says "if an account exists ...": failing here would tell who is registered
            LOGGER.warn("Password reset email could not be sent ({})", ex.getClass().getSimpleName());
        }
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static String normalize(String email) {
        if (email == null || email.isBlank()) throw new IllegalArgumentException("Email is required.");
        return email.trim().toLowerCase(Locale.ROOT);
    }
}

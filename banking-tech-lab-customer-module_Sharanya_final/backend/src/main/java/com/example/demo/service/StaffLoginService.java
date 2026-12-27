package com.example.demo.service;

import com.example.demo.entity.AuthUser;
import com.example.demo.entity.AuditEntityListener;
import com.example.demo.entity.LoginChangeLog;
import com.example.demo.entity.LoginEmailChangeOtp;
import com.example.demo.exception.ConflictException;
import com.example.demo.exception.EmailDeliveryException;
import com.example.demo.exception.OtpException;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.repository.AuthUserRepository;
import com.example.demo.repository.LoginChangeLogRepository;
import com.example.demo.repository.LoginEmailChangeOtpRepository;
import com.example.demo.security.Role;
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
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What a bank officer or admin can do with an existing CUSTOMER login while creating a customer: find one that has
 * no customer profile yet, check its registered email and phone against the customer's, and, for a login registered
 * with details the customer no longer has, correct its email (confirmed by a code sent to the new address) or phone,
 * or close it if it was abandoned (closing frees its email and phone for a new registration). A login that is
 * already linked to a customer can never be changed or closed here. Every change is recorded with who, when and why.
 */
@Service
public class StaffLoginService {

    private static final Logger LOGGER = LoggerFactory.getLogger(StaffLoginService.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MAX_ATTEMPTS = 5;
    private static final int OTP_TTL_MINUTES = 10;
    private static final int RESEND_WAIT_SECONDS = 60;
    private static final String PHONE = "\\+?\\d{10,15}";

    public record LoginOption(Long userId, String username, String email, String phone) {
    }

    private final AuthUserRepository users;
    private final AuthUserHistoryService authUserHistory;
    private final CustomerService customers;
    private final LoginChangeLogRepository changeLog;
    private final LoginEmailChangeOtpRepository emailOtps;
    private final PasswordEncoder passwordEncoder;
    private final JavaMailSender mailSender;
    private final CustomerAccessService access;
    private final String fromAddress;

    public StaffLoginService(AuthUserRepository users, AuthUserHistoryService authUserHistory, CustomerService customers, LoginChangeLogRepository changeLog,
                             LoginEmailChangeOtpRepository emailOtps, PasswordEncoder passwordEncoder,
                             JavaMailSender mailSender, CustomerAccessService access,
                             @Value("${app.mail.from:no-reply@localhost}") String fromAddress) {
        this.users = users;
        this.authUserHistory = authUserHistory;
        this.customers = customers;
        this.changeLog = changeLog;
        this.emailOtps = emailOtps;
        this.passwordEncoder = passwordEncoder;
        this.mailSender = mailSender;
        this.access = access;
        this.fromAddress = fromAddress;
    }

    /** CUSTOMER logins that aren't closed and have no customer profile, whose username contains {@code query}. */
    @Transactional(readOnly = true)
    public List<LoginOption> search(String query) {
        String part = query == null ? "" : query.trim();
        if (part.length() < 2) {
            return List.of();
        }
        return users.findTop25ByUsrRoleAndUsrUsernameContainingIgnoreCaseOrderByUsrUsername(Role.CUSTOMER.name(), part).stream()
                .filter(u -> !closed(u) && !customers.isLoginLinked(u.getUsrId()))
                .limit(10)
                .map(StaffLoginService::option)
                .toList();
    }

    /** The login's masked details next to how they compare with the email and phone typed for the customer. */
    @Transactional(readOnly = true)
    public Map<String, Object> match(Long userId, String email, String phone) {
        AuthUser login = linkable(userId);
        LoginMatch m = LoginMatch.of(login, email, phone);
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("login", option(login));
        out.put("state", !m.complete() ? "INCOMPLETE" : m.problem() == null ? "MATCH" : "MISMATCH");
        out.put("emailMatches", m.emailMatches());
        out.put("phoneMatches", m.phoneMatches());
        out.put("message", m.problem() == null ? "Matches the customer's details" : m.problem());
        return out;
    }

    /** Sends a code to the login's new email address; the change takes effect once the code is confirmed. */
    @Transactional
    public Map<String, String> sendEmailCode(Long userId, String rawEmail) {
        AuthUser login = editable(userId);
        String email = normalizeEmail(rawEmail);
        requireFree(login, email, null);
        LocalDateTime now = LocalDateTime.now();
        LoginEmailChangeOtp pending = emailOtps.findById(userId).orElseGet(LoginEmailChangeOtp::new);
        if (pending.getLastSentAt() != null && email.equals(pending.getNewEmail())
                && pending.getLastSentAt().plusSeconds(RESEND_WAIT_SECONDS).isAfter(now)) {
            throw OtpException.resendWait();
        }
        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromAddress);
        message.setTo(email);
        message.setSubject("Confirm your new ManiVault email address");
        message.setText("Your bank is updating the email address of your ManiVault login. Your confirmation code is "
                + code + ". It expires in 10 minutes. Give it only to the bank officer helping you.");
        try {
            mailSender.send(message);
        } catch (RuntimeException ex) {
            LOGGER.warn("Login email-change code could not be sent ({})", ex.getClass().getSimpleName());
            throw new EmailDeliveryException("Could not send the confirmation code to the new email address. Check it and try again.", ex);
        }
        pending.setUsrId(userId);
        pending.setNewEmail(email);
        pending.setCodeHash(passwordEncoder.encode(code));
        pending.setExpiresAt(now.plusMinutes(OTP_TTL_MINUTES));
        pending.setLastSentAt(now);
        pending.setAttempts(0);
        emailOtps.save(pending);
        return Map.of("sentTo", LoginMatch.maskEmail(email));
    }

    /**
     * Corrects the login's email and/or phone. A new email needs the code sent to it. The login keeps its username
     * and password. Returns the updated login (masked).
     */
    @Transactional(noRollbackFor = OtpException.class)
    public LoginOption correct(Long userId, String rawEmail, String code, String rawPhone) {
        AuthUser login = editable(userId);
        String email = rawEmail == null || rawEmail.isBlank() ? null : normalizeEmail(rawEmail);
        String phone = rawPhone == null || rawPhone.isBlank() ? null : rawPhone.trim();
        boolean emailChanges = email != null && !email.equalsIgnoreCase(String.valueOf(login.getUsrEmail()));
        boolean phoneChanges = phone != null && !phone.equals(login.getUsrPhone());
        if (!emailChanges && !phoneChanges) {
            throw new IllegalArgumentException("Enter a new email address or phone number for this login.");
        }
        if (phoneChanges && !phone.matches(PHONE)) {
            throw new IllegalArgumentException("Phone number must be 10 to 15 digits, with an optional leading +");
        }
        requireFree(login, emailChanges ? email : null, phoneChanges ? phone : null);
        if (emailChanges) {
            confirmEmailCode(userId, email, code);
        }
        LocalDateTime now = LocalDateTime.now();
        String actor = access.actor();
        if (emailChanges) {
            changeLog.save(new LoginChangeLog(userId, "EMAIL_CHANGED", LoginMatch.maskEmail(login.getUsrEmail()),
                    LoginMatch.maskEmail(email), "", actor, now));
            login.setUsrEmail(email);
            login.setUsrEmailVerified(true);
        }
        if (phoneChanges) {
            changeLog.save(new LoginChangeLog(userId, "PHONE_CHANGED", LoginMatch.maskPhone(login.getUsrPhone()),
                    LoginMatch.maskPhone(phone), "", actor, now));
            login.setUsrPhone(phone);
        }
        login.setUsrCrudVal("U");
        AuditEntityListener.stampNow(login, actor, "U");
        AuthUser saved = users.save(login);
        authUserHistory.record(saved);
        return option(saved);
    }

    /** Closes an abandoned login: it can no longer sign in, and its email and phone are free to register again. */
    @Transactional
    public void close(Long userId, String rawReason) {
        AuthUser login = editable(userId);
        String reason = requireReason(rawReason);
        changeLog.save(new LoginChangeLog(userId, "CLOSED", null, null, reason, access.actor(), LocalDateTime.now()));
        login.setUsrSts("CLOSED");
        login.setUsrCrudVal("D");
        AuditEntityListener.stampNow(login, access.actor(), "D");
        users.save(login);
        authUserHistory.record(login);
        emailOtps.deleteById(userId);
    }

    private void confirmEmailCode(Long userId, String email, String code) {
        LoginEmailChangeOtp pending = emailOtps.findById(userId).orElseThrow(OtpException::invalid);
        if (!email.equals(pending.getNewEmail())) {
            throw OtpException.invalid();
        }
        if (pending.getExpiresAt().isBefore(LocalDateTime.now())) {
            emailOtps.delete(pending);
            throw OtpException.expired();
        }
        if (pending.getAttempts() >= MAX_ATTEMPTS) {
            throw OtpException.tooManyAttempts();
        }
        if (code == null || !code.matches("\\d{6}") || !passwordEncoder.matches(code, pending.getCodeHash())) {
            pending.setAttempts(pending.getAttempts() + 1);
            emailOtps.save(pending);
            throw pending.getAttempts() >= MAX_ATTEMPTS ? OtpException.tooManyAttempts() : OtpException.invalid();
        }
        emailOtps.delete(pending);
    }

    /** Another login that isn't closed may not already hold the email or phone. */
    private void requireFree(AuthUser login, String email, String phone) {
        if (email != null && users.findByUsrEmailIgnoreCase(email).stream()
                .anyMatch(u -> !u.getUsrId().equals(login.getUsrId()) && !closed(u))) {
            throw new ConflictException("Another login already uses this email address.", "EMAIL_ALREADY_REGISTERED");
        }
        if (phone != null && users.findByUsrPhone(phone).stream()
                .anyMatch(u -> !u.getUsrId().equals(login.getUsrId()) && !closed(u))) {
            throw new ConflictException("Another login already uses this phone number.", "PHONE_ALREADY_REGISTERED");
        }
    }

    /** A CUSTOMER login that isn't closed and has no customer profile (the only kind that can be linked). */
    private AuthUser linkable(Long userId) {
        AuthUser login = users.findById(userId)
                .filter(u -> Role.CUSTOMER.name().equals(u.getUsrRole()))
                .orElseThrow(() -> new ResourceNotFoundException("No customer login with this id", "LOGIN_NOT_FOUND"));
        if (closed(login)) {
            throw new ConflictException("This login is closed.", "LOGIN_CLOSED");
        }
        if (customers.isLoginLinked(userId)) {
            throw new ConflictException("This login is already linked to a customer profile, so it can't be changed or closed here.",
                    "LOGIN_LINKED");
        }
        return login;
    }

    private AuthUser editable(Long userId) {
        return linkable(userId);
    }

    private static String requireReason(String reason) {
        String r = reason == null ? "" : reason.trim();
        if (r.isEmpty()) {
            throw new IllegalArgumentException("Give a reason for this change.");
        }
        if (r.length() > 500) {
            throw new IllegalArgumentException("Keep the reason under 500 characters");
        }
        return r;
    }

    private static String normalizeEmail(String value) {
        String email = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        if (!email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
            throw new IllegalArgumentException("Enter a valid email address, such as name@example.com");
        }
        return email;
    }

    private static boolean closed(AuthUser u) {
        return u.getUsrSts() != null && "CLOSED".equalsIgnoreCase(u.getUsrSts().trim());
    }

    private static LoginOption option(AuthUser u) {
        return new LoginOption(u.getUsrId(), u.getUsrUsername(), LoginMatch.maskEmail(u.getUsrEmail()),
                LoginMatch.maskPhone(u.getUsrPhone()));
    }
}

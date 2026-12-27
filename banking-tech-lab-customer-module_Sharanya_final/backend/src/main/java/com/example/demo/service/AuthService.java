package com.example.demo.service;

import com.example.demo.dto.CreateUserRequest;
import com.example.demo.dto.LoginRequest;
import com.example.demo.dto.LoginResponse;
import com.example.demo.dto.RegistrationRequest;
import com.example.demo.dto.RegistrationResponse;
import com.example.demo.entity.AuthUser;
import com.example.demo.entity.AuditEntityListener;
import com.example.demo.exception.ConflictException;
import com.example.demo.exception.InvalidCredentialsException;
import com.example.demo.exception.InvalidRoleException;
import com.example.demo.exception.UsernameAlreadyExistsException;
import com.example.demo.repository.AuthUserRepository;
import com.example.demo.security.JwtService;
import com.example.demo.security.Role;
import com.example.demo.util.Usernames;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.time.Instant;

@Service
public class AuthService {

    private static final String INVALID_CREDENTIALS_MESSAGE = "Invalid username or password";

    // Roles an ADMIN is allowed to hand out through POST /api/auth/users.
    // CUSTOMER is deliberately excluded — that only ever comes from
    // self-registration via POST /api/auth/register. Backed by the Role
    // enum (see com.example.demo.security.Role — A3.1) rather than raw
    // string literals.
    private static final Set<Role> ADMIN_ASSIGNABLE_ROLES = EnumSet.of(Role.BANK_OFFICER, Role.ADMIN);

    private final AuthUserRepository authUserRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RegistrationEmailOtpService emailOtpService;
    private final CustomerService customerService;
    private final AuthUserHistoryService authUserHistory;
    private final ConcurrentHashMap<String, LoginFailureState> loginFailures = new ConcurrentHashMap<>();

    private static final class LoginFailureState { int failures; Instant lockedUntil; }

    public AuthService(AuthUserRepository authUserRepository, PasswordEncoder passwordEncoder, JwtService jwtService,
                       RegistrationEmailOtpService emailOtpService, CustomerService customerService,
                       AuthUserHistoryService authUserHistory) {
        this.authUserRepository = authUserRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.emailOtpService = emailOtpService;
        this.customerService = customerService;
        this.authUserHistory = authUserHistory;
    }

    @Transactional
    public RegistrationResponse register(RegistrationRequest request) {
        // Self-registration is always CUSTOMER — BANK_OFFICER and ADMIN
        // accounts are only ever provisioned via POST /api/auth/users by an
        // existing ADMIN (or, for the very first ADMIN, AdminInitializer).
        // Matches the swagger Role enum (CUSTOMER, BANK_OFFICER, ADMIN).
        requireUsernameAvailable(request.getUsername());
        // Same gate as before the OTP was sent, so a verified email cannot be paired with a different phone number.
        if (!Boolean.FALSE.equals(request.getBankCustomer())) {
            customerService.requireRegistrationMatchesBankRecord(request.getEmail(), request.getPhone());
        }
        requireNotRegistered(request.getEmail(), request.getPhone());
        emailOtpService.consumeVerificationToken(request.getEmail(), request.getEmailVerificationToken());

        AuthUser savedUser = createAndSaveUser(
                request.getUsername(), request.getEmail(), request.getPhone(), request.getPassword(),
                Role.CUSTOMER.name());
        return toRegistrationResponse(savedUser);
    }

    public String verifyEmail(String email, String code) { return emailOtpService.verifyCode(email, code); }

    public void sendEmailOtp(String email, String phone) { sendEmailOtp(email, phone, true); }

    /**
     * The email OTP only needs the email address. If a phone number is supplied it is checked here as well; either way
     * register() repeats the bank-record match (for a customer the bank already created) and the one-login-per-phone
     * rule, so a verified email can never be paired with a phone number that fails them.
     */
    public void sendEmailOtp(String email, String phone, Boolean bankCustomer) {
        if (phone != null && !phone.isBlank() && !Boolean.FALSE.equals(bankCustomer)) {
            customerService.requireRegistrationMatchesBankRecord(email, phone);
        }
        requireNotRegistered(email, phone);
        emailOtpService.sendCode(email);
    }

    /**
     * One login per email address and per phone number: a second customer cannot reuse either. A CLOSED login
     * (an abandoned one a bank officer closed) no longer holds its email or phone.
     */
    private void requireNotRegistered(String email, String phone) {
        if (email != null && authUserRepository.findByUsrEmailIgnoreCase(email.trim()).stream().anyMatch(AuthService::notClosed)) {
            throw new ConflictException("An account is already registered with this email address. Sign in instead, or ask your branch for help.",
                    "EMAIL_ALREADY_REGISTERED");
        }
        if (phone != null && !phone.isBlank() && authUserRepository.findByUsrPhone(phone.trim()).stream().anyMatch(AuthService::notClosed)) {
            throw new ConflictException("An account is already registered with this phone number. Sign in instead, or ask your branch for help.",
                    "PHONE_ALREADY_REGISTERED");
        }
    }

    /**
     * POST /api/auth/users — an authenticated ADMIN provisions a BANK_OFFICER
     * or another ADMIN.
     *
     * The caller's own admin privilege is already enforced by the security
     * filter chain (hasRole("ADMIN") on this route, backed by the validated
     * JWT) before this method ever runs. The "role" on the incoming request
     * is never trusted as a statement about the CALLER — it only ever
     * describes the role of the new user being created.
     */
    @Transactional
    public RegistrationResponse createPrivilegedUser(CreateUserRequest request) {
        Role requestedRole;
        try {
            requestedRole = Role.fromString(request.getRole());
        } catch (IllegalArgumentException ex) {
            throw new InvalidRoleException("role must be one of " + ADMIN_ASSIGNABLE_ROLES);
        }
        if (!ADMIN_ASSIGNABLE_ROLES.contains(requestedRole)) {
            throw new InvalidRoleException("role must be one of " + ADMIN_ASSIGNABLE_ROLES);
        }

        AuthUser savedUser = createAndSaveUser(
                request.getUsername(), request.getEmail(), null, request.getPassword(),
                requestedRole.name());
        return toRegistrationResponse(savedUser);
    }

    /**
     * B2.5 — find the user by username
     * B2.6 — retrieve the stored BCrypt hash off that record
     * B2.7 — compare the supplied password against it
     * B2.8 — return a JWT + role on success, or a generic 401 on failure
     *
     * The same InvalidCredentialsException/message is used whether the
     * username doesn't exist or the password doesn't match, so the caller
     * can't use the error to enumerate valid usernames. Works identically
     * for CUSTOMER, BANK_OFFICER, and ADMIN logins — role is just whatever
     * is stored on the row.
     */
    public LoginResponse login(LoginRequest request) {
        String typed = request.getUsername().trim();
        AuthUser authUser = findLogin(typed).orElse(null);
        // The lockout follows the account, whichever of its username, email or customer ID was typed.
        String key = authUser != null ? "user:" + authUser.getUsrId() : "name:" + Usernames.key(typed);
        LoginFailureState state = loginFailures.get(key);
        if (state != null) synchronized (state) {
            if (state.lockedUntil != null && Instant.now().isBefore(state.lockedUntil)) {
                throw new com.example.demo.exception.TooManyAttemptsException("Too many failed login attempts. Try again in 3 minutes.");
            }
            if (state.lockedUntil != null) { state.failures = 0; state.lockedUntil = null; }
        }

        boolean passwordMatches = authUser != null && passwordEncoder.matches(request.getPassword(), authUser.getUsrPasswordHash());
        boolean accountActive = authUser == null || authUser.getUsrSts() == null
                || "ACTIVE".equalsIgnoreCase(authUser.getUsrSts().trim());
        boolean emailVerified = authUser == null || !Boolean.FALSE.equals(authUser.getUsrEmailVerified());
        if (!passwordMatches || !accountActive || !emailVerified) {
            LoginFailureState failed = loginFailures.computeIfAbsent(key, ignored -> new LoginFailureState());
            synchronized (failed) {
                failed.failures++;
                if (failed.failures >= 3) failed.lockedUntil = Instant.now().plusSeconds(180);
            }
            throw new InvalidCredentialsException(INVALID_CREDENTIALS_MESSAGE);
        }

        loginFailures.remove(key);

        String token = jwtService.generateToken(authUser.getUsrUsername(), authUser.getUsrRole());

        return new LoginResponse(
                token,
                "Bearer",
                jwtService.getExpirationSeconds(),
                authUser.getUsrRole()
        );
    }

    /**
     * The login a sign-in refers to: its username (any case), else its email address (if exactly one login that isn't
     * closed has it), else, for a customer linked to a profile, its customer ID. Staff have no customer ID.
     */
    private java.util.Optional<AuthUser> findLogin(String typed) {
        java.util.Optional<AuthUser> byName = authUserRepository.findFirstByUsrUsernameIgnoreCase(typed);
        if (byName.isPresent()) {
            return byName;
        }
        if (typed.contains("@")) {
            var byEmail = authUserRepository.findByUsrEmailIgnoreCase(typed).stream().filter(AuthService::notClosed).toList();
            return byEmail.size() == 1 ? java.util.Optional.of(byEmail.get(0)) : java.util.Optional.empty();
        }
        if (Usernames.looksLikeCustomerId(typed)) {
            return customerService.loginIdFor(typed.toUpperCase(java.util.Locale.ROOT))
                    .flatMap(authUserRepository::findById)
                    .filter(u -> Role.CUSTOMER.name().equals(u.getUsrRole()));
        }
        return java.util.Optional.empty();
    }

    /** After a password reset: any temporary sign-in lockout on this account is lifted. */
    public void clearLoginLockout(AuthUser user) {
        loginFailures.remove("user:" + user.getUsrId());
        loginFailures.remove("name:" + Usernames.key(user.getUsrUsername()));
    }

    private static boolean notClosed(AuthUser user) {
        return user.getUsrSts() == null || !"CLOSED".equalsIgnoreCase(user.getUsrSts().trim());
    }

    /** Usernames are not case sensitive: "Priya" is taken once "priya" is. New usernames must follow the rules too. */
    private void requireUsernameAvailable(String username) {
        if (username == null || !username.matches(Usernames.ALLOWED)) {
            throw new IllegalArgumentException(Usernames.RULE_MESSAGE);
        }
        if (Usernames.looksLikeCustomerId(username)) {
            throw new IllegalArgumentException(Usernames.CUSTOMER_ID_MESSAGE);
        }
        if (authUserRepository.existsByUsrUsernameIgnoreCase(username)) {
            throw new UsernameAlreadyExistsException("Username '" + username + "' is already registered");
        }
    }

    /** Shared by register() and createPrivilegedUser() — same uniqueness check, hashing, and audit fields either way. */
    private AuthUser createAndSaveUser(String rawUsername, String email, String phone, String rawPassword, String role) {
        String username = Usernames.clean(rawUsername);
        requireUsernameAvailable(username);

        AuthUser authUser = new AuthUser();
        authUser.setUsrUsername(username);
        authUser.setUsrEmail(email);
        authUser.setUsrPhone(phone == null ? null : phone.trim());
        authUser.setUsrPasswordHash(passwordEncoder.encode(rawPassword));
        authUser.setUsrRole(role);
        authUser.setUsrEmailVerified(true);
        authUser.setUsrSts("ACTIVE");
        authUser.setUsrCrudVal("C");
        AuditEntityListener.stampNow(authUser, null, "C");

        try {
            AuthUser saved = authUserRepository.saveAndFlush(authUser);
            authUserHistory.record(saved);
            return saved;
        } catch (org.springframework.dao.DataIntegrityViolationException raced) {
            // someone registered the same username a moment earlier (the unique index caught it)
            throw new UsernameAlreadyExistsException("Username '" + username + "' is already registered");
        }
    }

    private RegistrationResponse toRegistrationResponse(AuthUser savedUser) {
        return new RegistrationResponse(
                savedUser.getUsrId(),
                savedUser.getUsrUsername(),
                savedUser.getUsrEmail(),
                savedUser.getUsrRole(),
                savedUser.getUsrSts()
        );
    }
}

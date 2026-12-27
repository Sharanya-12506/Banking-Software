package com.example.demo.controller;

import com.example.demo.dto.CreateUserRequest;
import com.example.demo.dto.LoginRequest;
import com.example.demo.dto.LoginResponse;
import com.example.demo.dto.RegistrationRequest;
import com.example.demo.dto.RegistrationResponse;
import com.example.demo.dto.EmailOtpCodeRequest;
import com.example.demo.dto.EmailOtpVerificationResponse;
import com.example.demo.dto.PasswordResetRequest;
import com.example.demo.service.AuthService;
import com.example.demo.service.PasswordResetService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// Base path moved from "/api" to "/api/auth" so register AND login both
// match the swagger contract's /api/auth/{register,login} paths exactly.
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final PasswordResetService passwordReset;

    public AuthController(AuthService authService, PasswordResetService passwordReset) {
        this.authService = authService;
        this.passwordReset = passwordReset;
    }

    /** Forgot password, step 1. Always the same answer, so nobody can tell whether an account exists. */
    @PostMapping("/password-reset/send")
    public ResponseEntity<java.util.Map<String, String>> sendResetCode(@Valid @RequestBody PasswordResetRequest request) {
        passwordReset.sendCode(request.getEmail());
        return ResponseEntity.accepted().body(java.util.Map.of("message",
                "If an account exists for this email, we've sent a code"));
    }

    @PostMapping("/password-reset/verify")
    public ResponseEntity<java.util.Map<String, String>> verifyResetCode(@Valid @RequestBody PasswordResetRequest request) {
        return ResponseEntity.ok(java.util.Map.of("resetToken", passwordReset.verifyCode(request.getEmail(), request.getCode())));
    }

    @PostMapping("/password-reset/complete")
    public ResponseEntity<Void> completeReset(@Valid @RequestBody PasswordResetRequest request) {
        if (request.getNewPassword() == null) {
            throw new IllegalArgumentException("Password is required");
        }
        passwordReset.resetPassword(request.getEmail(), request.getResetToken(), request.getNewPassword());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/register")
    public ResponseEntity<RegistrationResponse> register(@Valid @RequestBody RegistrationRequest request) {
        RegistrationResponse response = authService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/email-otp/send")
    public ResponseEntity<Void> sendEmailOtp(@Valid @RequestBody EmailOtpCodeRequest request) {
        authService.sendEmailOtp(request.getEmail(), request.getPhone(), request.getBankCustomer());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/email-otp/verify")
    public ResponseEntity<EmailOtpVerificationResponse> verifyEmail(@Valid @RequestBody EmailOtpCodeRequest request) {
        String token = authService.verifyEmail(request.getEmail(), request.getCode());
        return ResponseEntity.ok(new EmailOtpVerificationResponse(token));
    }

    // B2.3/B2.4 — POST /api/auth/login per the swagger contract.
    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        LoginResponse response = authService.login(request);
        return ResponseEntity.ok(response);
    }

    // ADMIN-only, enforced twice (B4.2 — defense in depth):
    //   1. SecurityConfig's URL-pattern rule (hasRole("ADMIN")) rejects the
    //      request before it's even routed here.
    //   2. @PreAuthorize below re-checks the same rule at the method level,
    //      directly against the caller's ROLE_ADMIN authority (populated
    //      by JwtAuthenticationFilter from the JWT's "role" claim), so the
    //      requirement travels with the method even if the URL rule is
    //      ever changed or this endpoint is moved.
    // Either layer alone is enough to produce a 403 for a non-admin caller
    // and a 401 for a missing/invalid/expired token; see
    // UserManagementSecurityIntegrationTest for both roles and all 3
    // caller roles exercised end to end.
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/users")
    public ResponseEntity<RegistrationResponse> createUser(@Valid @RequestBody CreateUserRequest request) {
        RegistrationResponse response = authService.createPrivilegedUser(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}

package com.example.demo.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Date;

/**
 * Issues and validates JWTs.
 *
 * Token creation (B2.4/B2.8) and token validation (needed for the
 * JwtAuthenticationFilter protecting POST /api/auth/users) both live here,
 * sharing the same signing key/config — no separate "validator" class.
 */
@Component
public class JwtService {

    private final SecretKey signingKey;
    private final long expirationMs;

    public JwtService(
            @Value("${jwt.secret}") String secret,
            @Value("${jwt.expiration-ms}") long expirationMs) {
        this.signingKey = buildSigningKey(secret);
        this.expirationMs = expirationMs;
    }

    /**
     * Turns the configured jwt.secret into an HMAC-SHA signing key.
     *
     * Accepts either format so a misformatted secret no longer crashes
     * startup:
     *  1. A Base64 string that decodes to >= 32 bytes is used as the raw
     *     key (the original behavior — existing secrets keep working and
     *     tokens signed with them stay valid).
     *  2. Anything else (plain text such as "my-secret", or Base64 that is
     *     too short) is treated as a passphrase: its UTF-8 bytes are
     *     hashed with SHA-256 to produce a 256-bit key, which always
     *     satisfies HS256's minimum key length.
     *
     * Note: hashing makes a short secret *valid*, not *strong*. Use a long
     * random value outside local development.
     */
    private static SecretKey buildSigningKey(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException(
                    "jwt.secret is not set. Set the JWT_SECRET environment variable "
                            + "to a long random string (e.g. `openssl rand -base64 32`).");
        }
        String trimmed = secret.trim();

        try {
            byte[] decoded = Decoders.BASE64.decode(trimmed);
            if (decoded.length >= 32) {
                return Keys.hmacShaKeyFor(decoded);
            }
        } catch (RuntimeException notBase64) {
            // Not valid Base64 — fall through and treat it as a passphrase.
        }

        // A plain-text secret of >= 32 bytes is used as-is, the same way product-service and
        // calculator-service build their key, so one shared JWT_SECRET works across all modules.
        byte[] raw = trimmed.getBytes(StandardCharsets.UTF_8);
        if (raw.length >= 32) {
            return Keys.hmacShaKeyFor(raw);
        }

        try {
            byte[] hashed = MessageDigest.getInstance("SHA-256")
                    .digest(trimmed.getBytes(StandardCharsets.UTF_8));
            return Keys.hmacShaKeyFor(hashed);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available on this JVM", e);
        }
    }

    /**
     * Builds a signed JWT with the username as subject and the user's role
     * as a custom claim, per the LoginResponse contract in the swagger spec.
     */
    public String generateToken(String username, String role) {
        Date issuedAt = new Date();
        Date expiresAt = new Date(issuedAt.getTime() + expirationMs);

        return Jwts.builder()
                .subject(username)
                .claim("role", role)
                .issuedAt(issuedAt)
                .expiration(expiresAt)
                .signWith(signingKey)
                .compact();
    }

    /**
     * Validates the signature and expiration, and returns the claims
     * (subject = username, "role" claim) on success.
     *
     * Throws io.jsonwebtoken.JwtException (or a subclass — ExpiredJwtException,
     * SignatureException, MalformedJwtException, etc.) for anything invalid.
     * JwtAuthenticationFilter catches that and treats the request as
     * unauthenticated, which the security config turns into a 401.
     */
    public Claims parseToken(String token) {
        return Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    /** Seconds until expiry — feeds LoginResponse.expiresIn. */
    public long getExpirationSeconds() {
        return expirationMs / 1000;
    }
}


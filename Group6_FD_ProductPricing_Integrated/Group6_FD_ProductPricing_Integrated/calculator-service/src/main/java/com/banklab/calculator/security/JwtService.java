package com.banklab.calculator.security;

import com.banklab.calculator.config.CalculatorProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Date;
import java.util.Optional;

/**
 * Creates and checks JWT login tokens (Lab L2/L3).
 * The token carries "sub" = username and "role" = CUSTOMER / BANK_OFFICER / ADMIN.
 * The same secret must be used by every service (product-service too).
 */
@Service
public class JwtService {

    private final SecretKey key;
    private final long expirySeconds;

    public JwtService(CalculatorProperties properties) {
        CalculatorProperties.Jwt jwt = properties.jwt();
        byte[] bytes = jwt.secretBase64()
                ? Base64.getDecoder().decode(jwt.secret())
                : jwt.secret().getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("calculator.jwt.secret must contain at least 32 bytes");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
        this.expirySeconds = jwt.expirySeconds();
    }

    public String createToken(String username, String role) {
        long now = System.currentTimeMillis();
        return Jwts.builder()
                .subject(username)
                .claim("role", role)
                .issuedAt(new Date(now))
                .expiration(new Date(now + expirySeconds * 1000))
                .signWith(key)
                .compact();
    }

    /** Returns the claims if the token is genuine and not expired, otherwise empty. */
    public Optional<Claims> parse(String token) {
        try {
            return Optional.of(Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload());
        } catch (JwtException | IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    public long getExpirySeconds() {
        return expirySeconds;
    }
}

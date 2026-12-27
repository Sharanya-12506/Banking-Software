package com.banklab.fdservice.client;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;

import javax.crypto.SecretKey;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.banklab.fdservice.config.JwtAuthenticationFilter;

import io.jsonwebtoken.Jwts;

/**
 * Login token the FD service presents to Product &amp; Pricing on its own behalf
 * ("sub" = fd-service, "role" = SERVICE). Booking needs product and rate data
 * whoever makes the request, so it can't rely on a forwarded user token. Signed
 * with the shared JWT_SECRET; reused until a minute before it expires.
 */
@Component
public class ServiceTokenProvider {

    static final String SUBJECT = "fd-service";
    private static final long LIFETIME_MINUTES = 10;

    private final SecretKey key;
    private String token;
    private Instant refreshAt = Instant.EPOCH;

    public ServiceTokenProvider(@Value("${fd.jwt.secret:}") String secret) {
        this.key = secret == null || secret.isBlank() ? null : JwtAuthenticationFilter.buildSigningKey(secret.trim());
    }

    /** The bearer token, or null when JWT_SECRET isn't set (the upstream call is then rejected as 401). */
    public synchronized String token() {
        if (key == null) {
            return null;
        }
        Instant now = Instant.now();
        if (token == null || now.isAfter(refreshAt)) {
            Instant expiry = now.plus(LIFETIME_MINUTES, ChronoUnit.MINUTES);
            token = Jwts.builder()
                    .subject(SUBJECT)
                    .claim("role", "SERVICE")
                    .issuedAt(Date.from(now))
                    .expiration(Date.from(expiry))
                    .signWith(key)
                    .compact();
            refreshAt = expiry.minus(1, ChronoUnit.MINUTES);
        }
        return token;
    }
}

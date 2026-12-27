package com.example.demo.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtServiceTest {

    private static final String TEST_SECRET = "wELlrzgLdgUqv1gGrvgQmx9153+14FyGO34AYx0rxGs=";
    private static final long TEST_EXPIRATION_MS = 36000000L;

    private JwtService jwtService;
    private SecretKey verificationKey;

    @BeforeEach
    void setUp() {
        jwtService = new JwtService(TEST_SECRET, TEST_EXPIRATION_MS);
        verificationKey = Keys.hmacShaKeyFor(Decoders.BASE64.decode(TEST_SECRET));
    }

    @Test
    void generateToken_ContainsUsernameAndRoleClaims() {
        String token = jwtService.generateToken("akshat_user", "ADMIN");
        assertNotNull(token);

        Claims claims = Jwts.parser()
                .verifyWith(verificationKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();

        assertEquals("akshat_user", claims.getSubject());
        assertEquals("ADMIN", claims.get("role", String.class));
        assertNotNull(claims.getIssuedAt());
        assertNotNull(claims.getExpiration());
        assertTrue(claims.getExpiration().after(claims.getIssuedAt()));
    }

    @Test
    void getExpirationSeconds_ConvertsConfiguredMillisecondsToSeconds() {
        assertEquals(36000L, jwtService.getExpirationSeconds());
    }

    @Test
    void parseToken_ValidToken_ReturnsMatchingClaims() {
        String token = jwtService.generateToken("officer01", "BANK_OFFICER");

        Claims claims = jwtService.parseToken(token);

        assertEquals("officer01", claims.getSubject());
        assertEquals("BANK_OFFICER", claims.get("role", String.class));
    }

    @Test
    void parseToken_ExpiredToken_ThrowsJwtException() {
        // Build a token that already expired 1 second ago, using the same key.
        Date past = new Date(System.currentTimeMillis() - 60_000);
        Date evenFurtherPast = new Date(past.getTime() - 60_000);
        String expiredToken = Jwts.builder()
                .subject("officer01")
                .claim("role", "BANK_OFFICER")
                .issuedAt(evenFurtherPast)
                .expiration(past)
                .signWith(verificationKey)
                .compact();

        assertThrows(ExpiredJwtException.class, () -> jwtService.parseToken(expiredToken));
    }

    @Test
    void parseToken_TamperedSignature_ThrowsJwtException() {
        String token = jwtService.generateToken("officer01", "BANK_OFFICER");
        // Change the first signature character; flipping the last Base64 character
        // can affect only unused padding bits and leave the decoded signature intact.
        int signatureStart = token.lastIndexOf('.') + 1;
        char firstSignatureChar = token.charAt(signatureStart);
        char replacement = firstSignatureChar == 'A' ? 'B' : 'A';
        String tamperedToken = token.substring(0, signatureStart) + replacement + token.substring(signatureStart + 1);

        assertThrows(JwtException.class, () -> jwtService.parseToken(tamperedToken));
    }

    @Test
    void plainTextSecret_isAccepted_andTokensRoundTrip() {
        JwtService plain = new JwtService("Admin@123", TEST_EXPIRATION_MS);

        String token = plain.generateToken("jane", "CUSTOMER");
        Claims claims = plain.parseToken(token);

        assertEquals("jane", claims.getSubject());
        assertEquals("CUSTOMER", claims.get("role", String.class));
    }

    @Test
    void tokenSignedWithOneSecret_isRejectedByAnother() {
        JwtService a = new JwtService("secret-one", TEST_EXPIRATION_MS);
        JwtService b = new JwtService("secret-two", TEST_EXPIRATION_MS);

        String token = a.generateToken("jane", "CUSTOMER");

        assertThrows(JwtException.class, () -> b.parseToken(token));
    }

    @Test
    void blankSecret_failsWithClearMessage() {
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> new JwtService("  ", TEST_EXPIRATION_MS));
        assertTrue(ex.getMessage().contains("JWT_SECRET"));
    }
}

package com.banklab.calculator.security;

import com.banklab.calculator.TestSettings;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Login tokens (Lab L2/L3): created with the shared secret and checked on every call. */
class JwtServiceTest {

    private final JwtService jwt = new JwtService(TestSettings.local("PROFILE"));

    @Test
    void a_token_carries_the_username_and_role() {
        String token = jwt.createToken("alice123", "CUSTOMER");
        var claims = jwt.parse(token).orElseThrow();
        assertEquals("alice123", claims.getSubject());
        assertEquals("CUSTOMER", claims.get("role"));
    }

    @Test
    void a_tampered_token_is_rejected() {
        String token = jwt.createToken("alice123", "CUSTOMER");
        String tampered = token.substring(0, token.length() - 2) + (token.endsWith("aa") ? "bb" : "aa");
        assertFalse(jwt.parse(tampered).isPresent());
    }

    @Test
    void a_token_signed_with_another_secret_is_rejected() {
        var other = new JwtService(new com.banklab.calculator.config.CalculatorProperties(
                TestSettings.local("PROFILE").rates(),
                new com.banklab.calculator.config.CalculatorProperties.Jwt(
                        "a-completely-different-secret-value-1234567890", false, 3600),
                TestSettings.local("PROFILE").categories(),
                TestSettings.local("PROFILE").customer(),
                TestSettings.local("PROFILE").devAuth(),
                TestSettings.local("PROFILE").product(),
                TestSettings.local("PROFILE").report()));
        assertFalse(jwt.parse(other.createToken("bob", "CUSTOMER")).isPresent());
        assertTrue(jwt.parse(jwt.createToken("bob", "CUSTOMER")).isPresent());
    }
}

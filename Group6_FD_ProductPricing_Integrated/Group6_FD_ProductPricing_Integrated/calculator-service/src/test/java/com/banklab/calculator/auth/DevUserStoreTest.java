package com.banklab.calculator.auth;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The four demo users of the dev login stand-in (Lab L2 password checking). */
class DevUserStoreTest {

    private final DevUserStore users = new DevUserStore();

    @Test
    void correct_password_logs_in_and_returns_role_and_categories() {
        var user = users.authenticate("alice123", "Alice@123");
        assertTrue(user.isPresent());
        assertEquals("CUSTOMER", user.get().role());
        assertEquals(List.of("SENIOR", "EMPLOYEE"), user.get().categories());
    }

    @Test
    void wrong_password_is_refused() {
        assertFalse(users.authenticate("alice123", "wrong").isPresent());
        assertFalse(users.authenticate("nobody", "Alice@123").isPresent());
    }

    @Test
    void passwords_are_stored_only_as_bcrypt_hashes() {
        var user = users.find("bob").orElseThrow();
        assertFalse(user.passwordHash().contains("Bob@12345"));
        assertTrue(user.passwordHash().startsWith("$2"));
    }
}

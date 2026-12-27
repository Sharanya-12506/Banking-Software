package com.example.demo.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Checks the shared key that other modules send with internal calls (X-Internal-Key). */
public final class InternalKey {

    private InternalKey() {
    }

    /** True only when a key is configured and the presented key matches it, compared in constant time. */
    public static boolean matches(String configured, String presented) {
        if (configured == null || configured.isBlank() || presented == null) {
            return false;
        }
        return MessageDigest.isEqual(configured.getBytes(StandardCharsets.UTF_8), presented.getBytes(StandardCharsets.UTF_8));
    }
}

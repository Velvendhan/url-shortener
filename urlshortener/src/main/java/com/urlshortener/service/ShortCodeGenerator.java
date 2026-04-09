package com.urlshortener.service;

import org.springframework.stereotype.Component;

import java.security.SecureRandom;

/**
 * Generates cryptographically random Base62 short codes.
 *
 * Base62 alphabet = [0-9 A-Z a-z] (62 characters).
 * A 7-character code gives 62^7 ≈ 3.5 trillion combinations —
 * more than enough for practical URL shorteners.
 *
 * Collision Strategy
 * ──────────────────
 * We use random generation and check for collisions in the DB
 * (see UrlService). The probability of a collision at 1 billion
 * existing codes is ≈ 0.03% per attempt — negligible with one retry.
 *
 * Alternative: Snowflake ID → Base62 (monotonically increasing,
 * zero collisions) — swap encode(snowflakeId) for distributed setups.
 */
@Component
public class ShortCodeGenerator {

    private static final String ALPHABET =
        "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    private static final int ALPHABET_SIZE = ALPHABET.length(); // 62
    private static final int DEFAULT_LENGTH = 7;

    private final SecureRandom random = new SecureRandom();

    /** Generate a random Base62 code of default length (7 chars). */
    public String generate() {
        return generate(DEFAULT_LENGTH);
    }

    /** Generate a random Base62 code of the given length. */
    public String generate(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET_SIZE)));
        }
        return sb.toString();
    }

    /**
     * Encode a numeric ID into Base62.
     * Useful for Snowflake-ID based generation strategies.
     */
    public String encode(long id) {
        if (id == 0) return String.valueOf(ALPHABET.charAt(0));
        StringBuilder sb = new StringBuilder();
        while (id > 0) {
            sb.append(ALPHABET.charAt((int)(id % ALPHABET_SIZE)));
            id /= ALPHABET_SIZE;
        }
        return sb.reverse().toString();
    }
}

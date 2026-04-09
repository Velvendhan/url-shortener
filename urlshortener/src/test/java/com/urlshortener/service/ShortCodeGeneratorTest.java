package com.urlshortener.service;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.*;

class ShortCodeGeneratorTest {

    private final ShortCodeGenerator generator = new ShortCodeGenerator();

    private static final String BASE62_PATTERN = "^[0-9A-Za-z]+$";

    @Test
    @DisplayName("generate() returns a 7-character Base62 string by default")
    void generate_defaultLength() {
        String code = generator.generate();
        assertThat(code).hasSize(7).matches(BASE62_PATTERN);
    }

    @ParameterizedTest
    @ValueSource(ints = {4, 6, 8, 10})
    @DisplayName("generate(n) returns a Base62 string of exactly n characters")
    void generate_customLength(int length) {
        String code = generator.generate(length);
        assertThat(code).hasSize(length).matches(BASE62_PATTERN);
    }

    @Test
    @DisplayName("generate() produces sufficiently unique codes (collision rate < 0.1%)")
    void generate_uniqueness() {
        int samples = 10_000;
        Set<String> seen = new HashSet<>(samples);
        for (int i = 0; i < samples; i++) {
            seen.add(generator.generate());
        }
        // Expect near-zero collisions in 10k samples
        assertThat(seen.size()).isGreaterThan((int)(samples * 0.999));
    }

    @Test
    @DisplayName("encode(0) returns the first Base62 character")
    void encode_zero() {
        assertThat(generator.encode(0)).isEqualTo("0");
    }

    @Test
    @DisplayName("encode() produces Base62-only characters for positive longs")
    void encode_positiveLong() {
        long id = 123_456_789L;
        String encoded = generator.encode(id);
        assertThat(encoded).matches(BASE62_PATTERN);
        assertThat(encoded).isNotBlank();
    }

    @Test
    @DisplayName("encode() produces different results for different inputs")
    void encode_differentInputs() {
        assertThat(generator.encode(1L))
            .isNotEqualTo(generator.encode(2L));
    }
}

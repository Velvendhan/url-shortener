package com.urlshortener.service;

import com.urlshortener.dto.UrlDto;
import com.urlshortener.entity.Url;
import com.urlshortener.exception.*;
import com.urlshortener.kafka.ClickEventProducer;
import com.urlshortener.repository.UrlRepository;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UrlServiceTest {

    @Mock UrlRepository       urlRepository;
    @Mock ShortCodeGenerator  codeGenerator;
    @Mock StringRedisTemplate redisTemplate;
    @Mock ValueOperations<String, String> valueOps;
    @Mock ClickEventProducer  clickEventProducer;
    @Mock RateLimiterService  rateLimiterService;

    @InjectMocks
    UrlService urlService;

    @BeforeEach
    void setup() {
        ReflectionTestUtils.setField(urlService, "baseUrl",          "http://localhost:8080");
        ReflectionTestUtils.setField(urlService, "defaultTtlSeconds", 86400L);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
    }

    // ─── shorten ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("shorten() creates a new short URL when no existing mapping found")
    void shorten_createsNewUrl() {
        // Arrange
        String longUrl = "https://example.com/very/long/path";
        when(urlRepository.findByLongUrl(longUrl)).thenReturn(Optional.empty());
        when(codeGenerator.generate()).thenReturn("abc1234");
        when(urlRepository.existsByShortCode("abc1234")).thenReturn(false);

        Url saved = Url.builder()
            .id(1L)
            .shortCode("abc1234")
            .longUrl(longUrl)
            .createdAt(Instant.now())
            .build();
        when(urlRepository.save(any(Url.class))).thenReturn(saved);

        // Act
        UrlDto.ShortenResponse response = urlService.shorten(
            UrlDto.ShortenRequest.builder().url(longUrl).build()
        );

        // Assert
        assertThat(response.getShortCode()).isEqualTo("abc1234");
        assertThat(response.getShortUrl()).isEqualTo("http://localhost:8080/abc1234");
        assertThat(response.getLongUrl()).isEqualTo(longUrl);
        verify(urlRepository).save(any(Url.class));
        verify(valueOps).set(eq("url:abc1234"), eq(longUrl), any());
    }

    @Test
    @DisplayName("shorten() returns existing short code for duplicate longUrl (idempotent)")
    void shorten_returnsExistingForDuplicateUrl() {
        String longUrl = "https://example.com";
        Url existing = Url.builder()
            .id(1L).shortCode("xyz9876").longUrl(longUrl).createdAt(Instant.now()).build();

        when(urlRepository.findByLongUrl(longUrl)).thenReturn(Optional.of(existing));

        UrlDto.ShortenResponse response = urlService.shorten(
            UrlDto.ShortenRequest.builder().url(longUrl).build()
        );

        assertThat(response.getShortCode()).isEqualTo("xyz9876");
        verify(urlRepository, never()).save(any());
        verify(codeGenerator, never()).generate();
    }

    @Test
    @DisplayName("shorten() retries on short code collision")
    void shorten_retriesOnCollision() {
        String longUrl = "https://collision-test.com";
        when(urlRepository.findByLongUrl(longUrl)).thenReturn(Optional.empty());
        // First two codes collide, third is unique
        when(codeGenerator.generate())
            .thenReturn("AAA1111")
            .thenReturn("BBB2222")
            .thenReturn("CCC3333");
        when(urlRepository.existsByShortCode("AAA1111")).thenReturn(true);
        when(urlRepository.existsByShortCode("BBB2222")).thenReturn(true);
        when(urlRepository.existsByShortCode("CCC3333")).thenReturn(false);

        Url saved = Url.builder()
            .id(2L).shortCode("CCC3333").longUrl(longUrl).createdAt(Instant.now()).build();
        when(urlRepository.save(any())).thenReturn(saved);

        UrlDto.ShortenResponse response = urlService.shorten(
            UrlDto.ShortenRequest.builder().url(longUrl).build()
        );

        assertThat(response.getShortCode()).isEqualTo("CCC3333");
        verify(codeGenerator, times(3)).generate();
    }

    @Test
    @DisplayName("shorten() with custom alias saves alias as short code")
    void shorten_customAlias() {
        String longUrl = "https://my-brand.com";
        String alias   = "mybrand";
        when(urlRepository.existsByCustomAlias(alias)).thenReturn(false);

        Url saved = Url.builder()
            .id(3L).shortCode(alias).longUrl(longUrl)
            .customAlias(alias).createdAt(Instant.now()).build();
        when(urlRepository.save(any())).thenReturn(saved);

        UrlDto.ShortenResponse response = urlService.shorten(
            UrlDto.ShortenRequest.builder().url(longUrl).customAlias(alias).build()
        );

        assertThat(response.getShortCode()).isEqualTo(alias);
        verify(urlRepository, never()).findByLongUrl(any());
    }

    @Test
    @DisplayName("shorten() throws AliasAlreadyExistsException for taken alias")
    void shorten_customAlias_alreadyTaken() {
        when(urlRepository.existsByCustomAlias("taken")).thenReturn(true);

        assertThatThrownBy(() -> urlService.shorten(
            UrlDto.ShortenRequest.builder()
                .url("https://test.com")
                .customAlias("taken")
                .build()
        )).isInstanceOf(AliasAlreadyExistsException.class);
    }

    // ─── resolve ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("resolve() returns cached URL on cache hit")
    void resolve_cacheHit() {
        when(valueOps.get("url:abc1234")).thenReturn("https://example.com");
        doNothing().when(rateLimiterService).checkRateLimit(any());

        String result = urlService.resolve("abc1234", "1.2.3.4", "curl", null);

        assertThat(result).isEqualTo("https://example.com");
        verify(urlRepository, never()).findByShortCode(any());
        verify(clickEventProducer).publishClickEvent(any());
    }

    @Test
    @DisplayName("resolve() falls back to DB on cache miss then warms cache")
    void resolve_cacheMiss_fallsBackToDb() {
        when(valueOps.get("url:miss123")).thenReturn(null);
        doNothing().when(rateLimiterService).checkRateLimit(any());

        Url url = Url.builder()
            .id(1L).shortCode("miss123")
            .longUrl("https://db-result.com").createdAt(Instant.now()).build();
        when(urlRepository.findByShortCode("miss123")).thenReturn(Optional.of(url));

        String result = urlService.resolve("miss123", "1.2.3.4", "Firefox", null);

        assertThat(result).isEqualTo("https://db-result.com");
        verify(valueOps).set(eq("url:miss123"), eq("https://db-result.com"), any());
        verify(clickEventProducer).publishClickEvent(any());
    }

    @Test
    @DisplayName("resolve() throws UrlNotFoundException for unknown short code")
    void resolve_notFound() {
        when(valueOps.get(any())).thenReturn(null);
        when(urlRepository.findByShortCode("unknown")).thenReturn(Optional.empty());
        doNothing().when(rateLimiterService).checkRateLimit(any());

        assertThatThrownBy(() ->
            urlService.resolve("unknown", "1.2.3.4", "Agent", null)
        ).isInstanceOf(UrlNotFoundException.class);
    }

    @Test
    @DisplayName("resolve() throws UrlExpiredException for expired link")
    void resolve_expired() {
        when(valueOps.get(any())).thenReturn(null);
        doNothing().when(rateLimiterService).checkRateLimit(any());

        Url expired = Url.builder()
            .id(9L).shortCode("old1234")
            .longUrl("https://gone.com")
            .createdAt(Instant.now().minusSeconds(10000))
            .expiresAt(Instant.now().minusSeconds(1))   // expired 1 second ago
            .build();
        when(urlRepository.findByShortCode("old1234")).thenReturn(Optional.of(expired));

        assertThatThrownBy(() ->
            urlService.resolve("old1234", "1.2.3.4", "Agent", null)
        ).isInstanceOf(UrlExpiredException.class);
    }
}

package com.urlshortener.service;

import com.urlshortener.dto.UrlDto;
import com.urlshortener.entity.Url;
import com.urlshortener.exception.*;
import com.urlshortener.kafka.ClickEventMessage;
import com.urlshortener.kafka.ClickEventProducer;
import com.urlshortener.repository.UrlRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Core business logic for URL shortening and redirection.
 *
 * Cache strategy (Read-Through / Write-Around)
 * ─────────────────────────────────────────────
 *  SHORTEN : write to PostgreSQL, then populate Redis.
 *  REDIRECT: check Redis first → if miss, load from Postgres and populate Redis.
 *  EVICT   : on expiry/delete, remove key from Redis.
 *
 * TTL in Redis:
 *  - Custom TTL if set by client.
 *  - Default TTL (app.cache.default-ttl-seconds) otherwise.
 *  - If the link itself has a sooner expiry, the Redis TTL mirrors that.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UrlService {

    private static final String CACHE_PREFIX = "url:";
    private static final int    MAX_COLLISION_RETRIES = 5;

    private final UrlRepository       urlRepository;
    private final ShortCodeGenerator  codeGenerator;
    private final StringRedisTemplate redisTemplate;
    private final ClickEventProducer  clickEventProducer;
    private final RateLimiterService  rateLimiterService;

    @Value("${app.base-url}")
    private String baseUrl;

    @Value("${app.cache.default-ttl-seconds:86400}")   // 24 h default
    private long defaultTtlSeconds;

    // ─────────────────────────── SHORTEN ────────────────────────────────────

    /**
     * Shorten a long URL.
     * Idempotent: if the same longUrl is submitted without a custom alias,
     * the existing short code is returned rather than creating a duplicate.
     */
    @Transactional
    public UrlDto.ShortenResponse shorten(UrlDto.ShortenRequest request) {
        String longUrl     = request.getUrl().trim();
        String customAlias = request.getCustomAlias();

        // ── Custom alias path ────────────────────────────────────────────────
        if (customAlias != null && !customAlias.isBlank()) {
            return shortenWithCustomAlias(longUrl, customAlias, request.getTtlSeconds());
        }

        // ── Idempotency: reuse existing short code for duplicate longUrls ────
        Optional<Url> existing = urlRepository.findByLongUrl(longUrl);
        if (existing.isPresent() && !existing.get().isExpired()) {
            log.debug("Returning existing short code for longUrl={}", longUrl);
            return toResponse(existing.get());
        }

        // ── Generate new short code (with collision retry) ───────────────────
        String shortCode = generateUniqueCode();

        Url url = Url.builder()
            .shortCode(shortCode)
            .longUrl(longUrl)
            .expiresAt(computeExpiry(request.getTtlSeconds()))
            .build();

        url = urlRepository.save(url);
        warmCache(url);

        log.info("Created short URL: shortCode={} longUrl={}", shortCode, longUrl);
        return toResponse(url);
    }

    private UrlDto.ShortenResponse shortenWithCustomAlias(
        String longUrl, String alias, Long ttlSeconds
    ) {
        if (urlRepository.existsByCustomAlias(alias)) {
            throw new AliasAlreadyExistsException(alias);
        }

        Url url = Url.builder()
            .shortCode(alias)
            .longUrl(longUrl)
            .customAlias(alias)
            .expiresAt(computeExpiry(ttlSeconds))
            .build();

        url = urlRepository.save(url);
        warmCache(url);

        log.info("Created custom alias: shortCode={} longUrl={}", alias, longUrl);
        return toResponse(url);
    }

    // ─────────────────────────── REDIRECT ───────────────────────────────────

    /**
     * Resolve a short code to a long URL and publish a click event.
     *
     * @param shortCode  the short code from the request path
     * @param ipAddress  client IP (for analytics)
     * @param userAgent  client User-Agent (for analytics)
     * @param referer    HTTP Referer header (for analytics)
     * @return the original long URL
     */
    @Transactional(readOnly = true)
    public String resolve(
        String shortCode,
        String ipAddress,
        String userAgent,
        String referer
    ) {
        // ── Rate limit check ─────────────────────────────────────────────────
        rateLimiterService.checkRateLimit(ipAddress);

        // ── Redis cache lookup ───────────────────────────────────────────────
        String cacheKey = CACHE_PREFIX + shortCode;
        String cachedUrl = redisTemplate.opsForValue().get(cacheKey);

        if (cachedUrl != null) {
            log.debug("Cache HIT for shortCode={}", shortCode);
            publishClickEvent(shortCode, cachedUrl, ipAddress, userAgent, referer);
            return cachedUrl;
        }

        // ── Cache MISS: fallback to PostgreSQL ───────────────────────────────
        log.debug("Cache MISS for shortCode={}, querying DB", shortCode);
        Url url = urlRepository.findByShortCode(shortCode)
            .orElseThrow(() -> new UrlNotFoundException(shortCode));

        if (url.isExpired()) {
            // Evict stale cache entry if somehow present
            redisTemplate.delete(cacheKey);
            throw new UrlExpiredException(shortCode);
        }

        // Warm cache for next time
        warmCache(url);

        publishClickEvent(shortCode, url.getLongUrl(), ipAddress, userAgent, referer);
        return url.getLongUrl();
    }

    // ─────────────────────────── HELPERS ────────────────────────────────────

    private String generateUniqueCode() {
        for (int attempt = 0; attempt < MAX_COLLISION_RETRIES; attempt++) {
            String code = codeGenerator.generate();
            if (!urlRepository.existsByShortCode(code)) {
                return code;
            }
            log.warn("Short code collision detected (attempt {}): code={}", attempt + 1, code);
        }
        throw new CodeGenerationException(
            "Failed to generate unique short code after " + MAX_COLLISION_RETRIES + " attempts"
        );
    }

    private void warmCache(Url url) {
        String cacheKey = CACHE_PREFIX + url.getShortCode();
        long ttl = defaultTtlSeconds;

        // If link expires sooner than the default TTL, respect that
        if (url.getExpiresAt() != null) {
            long secondsUntilExpiry = Duration.between(Instant.now(), url.getExpiresAt()).toSeconds();
            if (secondsUntilExpiry <= 0) return; // already expired, don't cache
            ttl = Math.min(ttl, secondsUntilExpiry);
        }

        redisTemplate.opsForValue().set(cacheKey, url.getLongUrl(), Duration.ofSeconds(ttl));
    }

    private void publishClickEvent(
        String shortCode, String longUrl,
        String ip, String userAgent, String referer
    ) {
        ClickEventMessage event = ClickEventMessage.builder()
            .shortCode(shortCode)
            .longUrl(longUrl)
            .clickedAt(Instant.now())
            .ipAddress(ip)
            .userAgent(userAgent)
            .referer(referer)
            .build();

        clickEventProducer.publishClickEvent(event);
    }

    private Instant computeExpiry(Long ttlSeconds) {
        if (ttlSeconds == null || ttlSeconds <= 0) return null;
        return Instant.now().plusSeconds(ttlSeconds);
    }

    private UrlDto.ShortenResponse toResponse(Url url) {
        return UrlDto.ShortenResponse.builder()
            .shortUrl(baseUrl + "/" + url.getShortCode())
            .shortCode(url.getShortCode())
            .longUrl(url.getLongUrl())
            .createdAt(url.getCreatedAt())
            .expiresAt(url.getExpiresAt())
            .build();
    }
}

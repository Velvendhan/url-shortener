package com.urlshortener.service;

import com.urlshortener.exception.*;
import io.github.bucket4j.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sliding-window rate limiter using the Token Bucket algorithm (Bucket4j).
 *
 * For production: use the Bucket4j-Redis distributed backend so limits are
 * enforced across all app instances.  For simplicity this implementation uses
 * an in-process ConcurrentHashMap — swap to ProxyManager<String> backed by
 * Lettuce for true distributed rate limiting.
 *
 * Default: 100 requests / 60 seconds per IP.
 */
@Slf4j
@Service
public class RateLimiterService {

    @Value("${app.rate-limit.capacity:100}")
    private int capacity;

    @Value("${app.rate-limit.refill-tokens:100}")
    private int refillTokens;

    @Value("${app.rate-limit.refill-seconds:60}")
    private int refillSeconds;

    // In-process bucket cache (replace with Redis-backed ProxyManager in prod)
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    public void checkRateLimit(String ipAddress) {
        Bucket bucket = buckets.computeIfAbsent(ipAddress, this::newBucket);
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
        if (!probe.isConsumed()) {
            long retryAfterSeconds = probe.getNanosToWaitForRefill() / 1_000_000_000;
            log.warn("Rate limit exceeded for IP={}. Retry after {}s", ipAddress, retryAfterSeconds);
            throw new RateLimitExceededException(ipAddress);
        }
    }

    private Bucket newBucket(String ip) {
        return Bucket.builder()
            .addLimit(Bandwidth.classic(
                capacity,
                Refill.intervally(refillTokens, Duration.ofSeconds(refillSeconds))
            ))
            .build();
    }
}

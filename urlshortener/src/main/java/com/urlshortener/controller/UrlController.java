package com.urlshortener.controller;

import com.urlshortener.dto.UrlDto;
import com.urlshortener.service.UrlService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

import java.net.URI;

/**
 * Handles URL shortening and redirection.
 *
 *  POST /api/shorten          → shorten a long URL
 *  GET  /{shortCode}          → redirect to original URL (302)
 */
@Slf4j
@RestController
@RequiredArgsConstructor
public class UrlController {

    private final UrlService urlService;

    /**
     * Shorten a long URL.
     * Returns 201 Created with the short URL in the response body.
     */
    @PostMapping("/api/shorten")
    public ResponseEntity<UrlDto.ShortenResponse> shorten(
        @Valid @RequestBody UrlDto.ShortenRequest request
    ) {
        log.info("Shorten request for url={}", request.getUrl());
        UrlDto.ShortenResponse response = urlService.shorten(request);
        return ResponseEntity
            .status(HttpStatus.CREATED)
            .body(response);
    }

    /**
     * Redirect a short code to the original URL.
     *
     * Uses 302 (temporary redirect) so browsers don't cache it indefinitely,
     * allowing analytics to keep counting.  Use 301 for permanent/SEO use cases.
     *
     * Client IP resolution: checks X-Forwarded-For (set by load balancers/proxies)
     * before falling back to getRemoteAddr().
     */
    @GetMapping("/{shortCode}")
    public ResponseEntity<Void> redirect(
        @PathVariable String shortCode,
        HttpServletRequest request
    ) {
        String ip        = resolveClientIp(request);
        String userAgent = request.getHeader(HttpHeaders.USER_AGENT);
        String referer   = request.getHeader("Referer");

        log.debug("Redirect request: shortCode={} ip={}", shortCode, ip);

        String longUrl = urlService.resolve(shortCode, ip, userAgent, referer);

        return ResponseEntity
            .status(HttpStatus.FOUND)   // 302
            .location(URI.create(longUrl))
            .build();
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    /**
     * Extract the real client IP from the X-Forwarded-For header
     * (the first IP in the chain is the original client).
     * Falls back to remoteAddr when the header is absent.
     */
    private String resolveClientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}

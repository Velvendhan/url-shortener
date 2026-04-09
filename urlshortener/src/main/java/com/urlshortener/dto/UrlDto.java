package com.urlshortener.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.*;
import org.hibernate.validator.constraints.URL;

import java.time.Instant;
import java.util.List;

/**
 * All DTOs are co-located here for clarity.
 * In a larger project, split into separate files per feature.
 */
public class UrlDto {

    // ─────────────────────────── Request DTOs ───────────────────────────────

    /** Payload for POST /api/shorten */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ShortenRequest {

        @NotBlank(message = "URL must not be blank")
        @URL(message = "Must be a valid URL (include http:// or https://)")
        @Size(max = 2048, message = "URL too long (max 2048 chars)")
        private String url;

        /**
         * Optional custom alias, e.g. "my-cool-link".
         * Must be 3-50 alphanumeric/dash/underscore chars.
         */
        @Pattern(
            regexp = "^[a-zA-Z0-9_-]{3,50}$",
            message = "Custom alias must be 3-50 chars and contain only letters, digits, hyphens, underscores"
        )
        private String customAlias;

        /** Optional TTL in seconds. Null = never expires. */
        private Long ttlSeconds;
    }

    // ─────────────────────────── Response DTOs ──────────────────────────────

    /** Response for POST /api/shorten */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class ShortenResponse {
        private String shortUrl;
        private String shortCode;
        private String longUrl;
        private Instant createdAt;
        private Instant expiresAt;
    }

    /** Single click event row returned in analytics. */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class ClickEvent {
        private Instant clickedAt;
        private String ipAddress;
        private String userAgent;
        private String referer;
    }

    /** Aggregate analytics summary for GET /api/analytics/{shortCode} */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class AnalyticsResponse {
        private String shortCode;
        private String longUrl;
        private long totalClicks;
        private Instant createdAt;
        private Instant expiresAt;
        private List<ClickEvent> recentClicks;   // last N clicks
        private int page;
        private int pageSize;
        private long totalPages;
    }

    /** Standardised error envelope. */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ErrorResponse {
        private int status;
        private String error;
        private String message;
        private Instant timestamp;
        private String path;
    }
}

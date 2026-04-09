package com.urlshortener.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.urlshortener.dto.UrlDto;
import com.urlshortener.exception.*;
import com.urlshortener.service.AnalyticsService;
import com.urlshortener.service.UrlService;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest({UrlController.class, AnalyticsController.class})
class UrlControllerTest {

    @Autowired MockMvc     mvc;
    @Autowired ObjectMapper mapper;

    @MockBean UrlService       urlService;
    @MockBean AnalyticsService analyticsService;

    // ─── POST /api/shorten ────────────────────────────────────────────────────

    @Test
    @DisplayName("POST /api/shorten returns 201 with short URL")
    void shorten_returns201() throws Exception {
        UrlDto.ShortenRequest req = UrlDto.ShortenRequest.builder()
            .url("https://example.com/very/long/path")
            .build();

        UrlDto.ShortenResponse resp = UrlDto.ShortenResponse.builder()
            .shortUrl("http://localhost:8080/abc1234")
            .shortCode("abc1234")
            .longUrl("https://example.com/very/long/path")
            .createdAt(Instant.now())
            .build();

        when(urlService.shorten(any())).thenReturn(resp);

        mvc.perform(post("/api/shorten")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(req)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.shortCode").value("abc1234"))
            .andExpect(jsonPath("$.shortUrl").value("http://localhost:8080/abc1234"));
    }

    @Test
    @DisplayName("POST /api/shorten returns 400 for missing URL")
    void shorten_invalidBody_returns400() throws Exception {
        mvc.perform(post("/api/shorten")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("POST /api/shorten returns 400 for invalid URL format")
    void shorten_invalidUrlFormat_returns400() throws Exception {
        UrlDto.ShortenRequest req = UrlDto.ShortenRequest.builder()
            .url("not-a-valid-url")
            .build();

        mvc.perform(post("/api/shorten")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(req)))
            .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("POST /api/shorten returns 409 for taken custom alias")
    void shorten_takenAlias_returns409() throws Exception {
        when(urlService.shorten(any())).thenThrow(new AliasAlreadyExistsException("taken"));

        UrlDto.ShortenRequest req = UrlDto.ShortenRequest.builder()
            .url("https://example.com")
            .customAlias("taken")
            .build();

        mvc.perform(post("/api/shorten")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(req)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value("Conflict"));
    }

    // ─── GET /{shortCode} ────────────────────────────────────────────────────

    @Test
    @DisplayName("GET /{shortCode} returns 302 redirect")
    void redirect_returns302() throws Exception {
        when(urlService.resolve(eq("abc1234"), any(), any(), any()))
            .thenReturn("https://example.com/very/long/path");

        mvc.perform(get("/abc1234"))
            .andExpect(status().isFound())
            .andExpect(header().string("Location", "https://example.com/very/long/path"));
    }

    @Test
    @DisplayName("GET /{shortCode} returns 404 for unknown code")
    void redirect_unknownCode_returns404() throws Exception {
        when(urlService.resolve(eq("unknown"), any(), any(), any()))
            .thenThrow(new UrlNotFoundException("unknown"));

        mvc.perform(get("/unknown"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    @DisplayName("GET /{shortCode} returns 410 for expired link")
    void redirect_expiredLink_returns410() throws Exception {
        when(urlService.resolve(eq("expired"), any(), any(), any()))
            .thenThrow(new UrlExpiredException("expired"));

        mvc.perform(get("/expired"))
            .andExpect(status().isGone());
    }

    @Test
    @DisplayName("GET /{shortCode} returns 429 when rate limit exceeded")
    void redirect_rateLimitExceeded_returns429() throws Exception {
        when(urlService.resolve(eq("ratetest"), any(), any(), any()))
            .thenThrow(new RateLimitExceededException("1.2.3.4"));

        mvc.perform(get("/ratetest"))
            .andExpect(status().isTooManyRequests());
    }

    // ─── GET /api/analytics/{shortCode} ──────────────────────────────────────

    @Test
    @DisplayName("GET /api/analytics/{shortCode} returns analytics data")
    void analytics_returnsData() throws Exception {
        UrlDto.AnalyticsResponse resp = UrlDto.AnalyticsResponse.builder()
            .shortCode("abc1234")
            .longUrl("https://example.com")
            .totalClicks(42L)
            .createdAt(Instant.now())
            .build();

        when(analyticsService.getAnalytics("abc1234", 0, 20)).thenReturn(resp);

        mvc.perform(get("/api/analytics/abc1234"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.shortCode").value("abc1234"))
            .andExpect(jsonPath("$.totalClicks").value(42));
    }

    @Test
    @DisplayName("GET /api/analytics/{shortCode} returns 404 for unknown code")
    void analytics_unknownCode_returns404() throws Exception {
        when(analyticsService.getAnalytics(eq("noexist"), anyInt(), anyInt()))
            .thenThrow(new UrlNotFoundException("noexist"));

        mvc.perform(get("/api/analytics/noexist"))
            .andExpect(status().isNotFound());
    }
}

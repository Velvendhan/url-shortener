package com.urlshortener.controller;

import com.urlshortener.dto.UrlDto;
import com.urlshortener.service.AnalyticsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Exposes analytics data for a given short code.
 *
 *  GET /api/analytics/{shortCode}?page=0&size=20
 */
@Slf4j
@RestController
@RequestMapping("/api/analytics")
@RequiredArgsConstructor
public class AnalyticsController {

    private final AnalyticsService analyticsService;

    @GetMapping("/{shortCode}")
    public ResponseEntity<UrlDto.AnalyticsResponse> getAnalytics(
        @PathVariable String shortCode,
        @RequestParam(defaultValue = "0")  int page,
        @RequestParam(defaultValue = "20") int size
    ) {
        log.debug("Analytics request: shortCode={} page={} size={}", shortCode, page, size);
        return ResponseEntity.ok(analyticsService.getAnalytics(shortCode, page, size));
    }
}

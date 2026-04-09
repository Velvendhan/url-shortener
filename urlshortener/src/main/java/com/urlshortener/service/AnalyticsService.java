package com.urlshortener.service;

import com.urlshortener.dto.UrlDto;
import com.urlshortener.entity.Analytics;
import com.urlshortener.entity.Url;
import com.urlshortener.exception.*;
import com.urlshortener.repository.AnalyticsRepository;
import com.urlshortener.repository.UrlRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class AnalyticsService {

    private static final int DEFAULT_PAGE_SIZE = 20;

    private final AnalyticsRepository analyticsRepository;
    private final UrlRepository       urlRepository;

    @Transactional(readOnly = true)
    public UrlDto.AnalyticsResponse getAnalytics(String shortCode, int page, int size) {
        if (size <= 0 || size > 100) size = DEFAULT_PAGE_SIZE;

        Url url = urlRepository.findByShortCode(shortCode)
            .orElseThrow(() -> new UrlNotFoundException(shortCode));

        Page<Analytics> analyticsPage = analyticsRepository
            .findByShortCodeOrderByClickedAtDesc(shortCode, PageRequest.of(page, size));

        List<UrlDto.ClickEvent> events = analyticsPage.getContent().stream()
            .map(a -> UrlDto.ClickEvent.builder()
                .clickedAt(a.getClickedAt())
                .ipAddress(a.getIpAddress())
                .userAgent(a.getUserAgent())
                .referer(a.getReferer())
                .build())
            .toList();

        return UrlDto.AnalyticsResponse.builder()
            .shortCode(shortCode)
            .longUrl(url.getLongUrl())
            .totalClicks(url.getClickCount())
            .createdAt(url.getCreatedAt())
            .expiresAt(url.getExpiresAt())
            .recentClicks(events)
            .page(page)
            .pageSize(size)
            .totalPages(analyticsPage.getTotalPages())
            .build();
    }
}

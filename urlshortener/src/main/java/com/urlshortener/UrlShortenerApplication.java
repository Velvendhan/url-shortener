package com.urlshortener;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * Entry point for the URL Shortener Service.
 *
 * Architecture overview:
 *  ┌────────────┐     POST /api/shorten      ┌──────────────────┐
 *  │   Client   │ ─────────────────────────► │  UrlController   │
 *  │            │ ◄───────────────────────── │                  │
 *  │            │     GET /{shortCode}        │  AnalyticsCtrl   │
 *  └────────────┘ ─────────────────────────► └────────┬─────────┘
 *                                                     │
 *                         ┌───────────────────────────┼────────────────────────┐
 *                         ▼                           ▼                        ▼
 *                  ┌─────────────┐           ┌─────────────────┐     ┌─────────────────┐
 *                  │  UrlService │           │AnalyticsService │     │  RateLimitSvc   │
 *                  └──────┬──────┘           └────────┬────────┘     └─────────────────┘
 *                         │                           │
 *            ┌────────────┼──────────┐                │
 *            ▼            ▼          ▼                 ▼
 *       ┌─────────┐ ┌─────────┐ ┌────────┐    ┌─────────────┐
 *       │  Redis  │ │Postgres │ │ Kafka  │    │  Postgres   │
 *       │ (Cache) │ │  (DB)   │ │(Events)│    │ (Analytics) │
 *       └─────────┘ └─────────┘ └────────┘    └─────────────┘
 */
@SpringBootApplication
@EnableCaching
@EnableKafka
@EnableAsync
public class UrlShortenerApplication {

    public static void main(String[] args) {
        SpringApplication.run(UrlShortenerApplication.class, args);
    }
}

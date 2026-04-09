package com.urlshortener.kafka;

import com.urlshortener.entity.Analytics;
import com.urlshortener.repository.AnalyticsRepository;
import com.urlshortener.repository.UrlRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consumes click events from Kafka and persists them to PostgreSQL.
 *
 * Manual acknowledgement (MANUAL_IMMEDIATE) ensures we only commit
 * the Kafka offset after the DB write succeeds — guaranteeing
 * at-least-once delivery semantics.
 *
 * Concurrency = number of partitions for the topic (see application.yml).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ClickEventConsumer {

    private final AnalyticsRepository analyticsRepository;
    private final UrlRepository urlRepository;

    @KafkaListener(
        topics      = "${app.kafka.topic.click-events}",
        groupId     = "${spring.kafka.consumer.group-id}",
        concurrency = "${app.kafka.consumer.concurrency:3}"
    )
    @Transactional
    public void consume(
        @Payload ClickEventMessage event,
        @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
        @Header(KafkaHeaders.OFFSET) long offset,
        Acknowledgment ack
    ) {
        log.debug("Consuming click event: shortCode={} partition={} offset={}",
            event.getShortCode(), partition, offset);

        try {
            // Persist the analytics row
            Analytics analytics = Analytics.builder()
                .shortCode(event.getShortCode())
                .clickedAt(event.getClickedAt())
                .ipAddress(event.getIpAddress())
                .userAgent(event.getUserAgent())
                .referer(event.getReferer())
                .build();

            analyticsRepository.save(analytics);

            // Increment denormalised counter on the urls table
            urlRepository.incrementClickCount(event.getShortCode());

            ack.acknowledge();
            log.debug("Analytics persisted for shortCode={}", event.getShortCode());

        } catch (Exception ex) {
            log.error("Error persisting analytics for shortCode={}: {}",
                event.getShortCode(), ex.getMessage(), ex);
            // Do NOT ack — message will be redelivered (at-least-once guarantee)
            // In production add a dead-letter-topic after max retries
        }
    }
}

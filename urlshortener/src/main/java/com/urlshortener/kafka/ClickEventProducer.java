package com.urlshortener.kafka;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Component;

import java.util.concurrent.CompletableFuture;

/**
 * Publishes click events to the configured Kafka topic.
 *
 * Keyed by shortCode so that all events for the same link land on
 * the same partition (preserving order per short code).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ClickEventProducer {

    private final KafkaTemplate<String, ClickEventMessage> kafkaTemplate;

    @Value("${app.kafka.topic.click-events}")
    private String clickEventsTopic;

    /**
     * Fire-and-forget with callback logging.
     * Kafka client handles retries internally (see producer config).
     */
    public void publishClickEvent(ClickEventMessage event) {
        CompletableFuture<SendResult<String, ClickEventMessage>> future =
            kafkaTemplate.send(clickEventsTopic, event.getShortCode(), event);

        future.whenComplete((result, ex) -> {
            if (ex != null) {
                log.error("Failed to publish click event for shortCode={}: {}",
                    event.getShortCode(), ex.getMessage(), ex);
            } else {
                log.debug("Published click event for shortCode={} to partition={} offset={}",
                    event.getShortCode(),
                    result.getRecordMetadata().partition(),
                    result.getRecordMetadata().offset());
            }
        });
    }
}

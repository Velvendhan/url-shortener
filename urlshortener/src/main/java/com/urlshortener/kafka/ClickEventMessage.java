package com.urlshortener.kafka;

import lombok.*;

import java.io.Serializable;
import java.time.Instant;

/**
 * Immutable event published to Kafka on every redirect.
 * Jackson serialises this to JSON on the wire.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@ToString
public class ClickEventMessage implements Serializable {

    private String shortCode;
    private String longUrl;
    private Instant clickedAt;
    private String ipAddress;
    private String userAgent;
    private String referer;
}

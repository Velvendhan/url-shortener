package com.urlshortener.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/**
 * One row per click event, written by the Kafka consumer.
 *
 * Table: analytics
 *  - id         : surrogate PK
 *  - short_code : FK-like reference (not enforced for write throughput)
 *  - clicked_at : event timestamp
 *  - ip_address : client IP
 *  - user_agent : raw User-Agent header
 *  - referer    : HTTP Referer header (bonus field)
 */
@Entity
@Table(
    name = "analytics",
    indexes = {
        @Index(name = "idx_analytics_short_code", columnList = "short_code"),
        @Index(name = "idx_analytics_clicked_at", columnList = "clicked_at")
    }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Analytics {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "analytics_seq")
    @SequenceGenerator(name = "analytics_seq", sequenceName = "analytics_id_seq", allocationSize = 100)
    private Long id;

    @Column(name = "short_code", nullable = false, length = 20)
    private String shortCode;

    @Column(name = "clicked_at", nullable = false)
    private Instant clickedAt;

    @Column(name = "ip_address", length = 45)  // supports IPv6
    private String ipAddress;

    @Column(name = "user_agent", length = 512)
    private String userAgent;

    @Column(name = "referer", length = 1024)
    private String referer;
}

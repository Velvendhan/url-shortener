package com.urlshortener.config;

import com.urlshortener.kafka.ClickEventMessage;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.kafka.config.*;
import org.springframework.kafka.core.*;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.support.serializer.*;

import java.util.HashMap;
import java.util.Map;

/**
 * Kafka producer + consumer configuration.
 *
 * Producer settings optimised for throughput + durability:
 *  - acks=all         : leader + all in-sync replicas confirm before ack
 *  - retries=3        : auto-retry on transient errors
 *  - linger.ms=5      : small batching window for throughput
 *  - compression=snappy: reduces network + storage overhead
 *
 * Consumer settings for reliability:
 *  - enable.auto.commit=false : manual ack after successful DB write
 *  - isolation.level=read_committed : only see committed producer messages
 */
@Configuration
@EnableKafka
public class KafkaConfig {

    @Value("${spring.kafka.bootstrap-servers}")
    private String bootstrapServers;

    @Value("${spring.kafka.consumer.group-id}")
    private String consumerGroupId;

    @Value("${app.kafka.topic.click-events}")
    private String clickEventsTopic;

    @Value("${app.kafka.topic.partitions:6}")
    private int partitions;

    @Value("${app.kafka.topic.replication-factor:1}")
    private short replicationFactor;

    // ── Topic auto-creation ───────────────────────────────────────────────────

    /**
     * Declares the click-events topic.
     * In production, manage topics via Terraform / Kafka admin tools
     * and set app.kafka.topic.replication-factor=3 (one per broker).
     */
    @Bean
    public NewTopic clickEventsTopic() {
        return TopicBuilder.name(clickEventsTopic)
            .partitions(partitions)
            .replicas(replicationFactor)
            .build();
    }

    // ── Producer ─────────────────────────────────────────────────────────────

    @Bean
    public ProducerFactory<String, ClickEventMessage> producerFactory() {
        Map<String, Object> props = new HashMap<>();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG,     bootstrapServers);
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG,  StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class);

        // Durability
        props.put(ProducerConfig.ACKS_CONFIG,    "all");
        props.put(ProducerConfig.RETRIES_CONFIG, 3);

        // Throughput
        props.put(ProducerConfig.LINGER_MS_CONFIG,             5);
        props.put(ProducerConfig.BATCH_SIZE_CONFIG,            32_768); // 32 KB
        props.put(ProducerConfig.COMPRESSION_TYPE_CONFIG,      "snappy");
        props.put(ProducerConfig.BUFFER_MEMORY_CONFIG,         33_554_432L); // 32 MB

        // Idempotent producer (exactly-once on the producer side)
        props.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);

        return new DefaultKafkaProducerFactory<>(props);
    }

    @Bean
    public KafkaTemplate<String, ClickEventMessage> kafkaTemplate() {
        return new KafkaTemplate<>(producerFactory());
    }

    // ── Consumer ─────────────────────────────────────────────────────────────

    @Bean
    public ConsumerFactory<String, ClickEventMessage> consumerFactory() {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,  bootstrapServers);
        props.put(ConsumerConfig.GROUP_ID_CONFIG,           consumerGroupId);
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG,
            StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG,
            JsonDeserializer.class);

        // Manual offset commit
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG,  "earliest");

        // Read only committed messages (pairs with idempotent producer)
        props.put(ConsumerConfig.ISOLATION_LEVEL_CONFIG, "read_committed");

        // Throughput tuning
        props.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG,   500);
        props.put(ConsumerConfig.FETCH_MIN_BYTES_CONFIG,    1024);
        props.put(ConsumerConfig.FETCH_MAX_WAIT_MS_CONFIG,  500);

        // Trusted packages for JSON deserialization
        props.put(JsonDeserializer.TRUSTED_PACKAGES, "com.urlshortener.kafka");

        return new DefaultKafkaConsumerFactory<>(
            props,
            new StringDeserializer(),
            new JsonDeserializer<>(ClickEventMessage.class, false)
        );
    }

    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, ClickEventMessage>
    kafkaListenerContainerFactory() {
        ConcurrentKafkaListenerContainerFactory<String, ClickEventMessage> factory =
            new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(consumerFactory());

        // Manual acknowledgement — offset committed only after successful DB write
        factory.getContainerProperties()
            .setAckMode(ContainerProperties.AckMode.MANUAL_IMMEDIATE);

        // Batch listener for higher throughput (optional — comment out for simplicity)
        // factory.setBatchListener(true);

        return factory;
    }
}

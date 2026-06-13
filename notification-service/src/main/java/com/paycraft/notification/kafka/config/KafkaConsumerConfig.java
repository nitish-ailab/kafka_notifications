package com.paycraft.notification.kafka.config;

import com.paycraft.common.event.PaymentEvent;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.serializer.ErrorHandlingDeserializer;
import org.springframework.kafka.support.serializer.JsonDeserializer;
import org.springframework.util.backoff.FixedBackOff;

import java.util.HashMap;
import java.util.Map;

/**
 * Kafka Consumer Configuration for Notification Service.
 *
 * <h3>Interview Talking Points:</h3>
 * <ul>
 *   <li><b>Consumer Group</b>: notification-group. All instances of
 *       notification-service share this group, so Kafka distributes
 *       partitions among them (horizontal scaling).</li>
 *   <li><b>auto.offset.reset=earliest</b>: New consumers start reading
 *       from the beginning. Use "latest" if you only want new messages.</li>
 *   <li><b>enable.auto.commit=false</b>: We use MANUAL_IMMEDIATE ack mode.
 *       The consumer explicitly commits offsets after processing.
 *       This prevents message loss if the consumer crashes mid-processing.</li>
 *   <li><b>AckMode.MANUAL_IMMEDIATE</b>: Offset is committed immediately
 *       when ack() is called (not batched). This gives us at-least-once
 *       delivery semantics.</li>
 *   <li><b>ErrorHandlingDeserializer</b>: Wraps the actual deserializer
 *       to handle poison pills (malformed messages) gracefully instead
 *       of crashing the consumer.</li>
 *   <li><b>DefaultErrorHandler with FixedBackOff</b>: Retries failed
 *       messages 3 times with 1-second intervals before giving up.
 *       In production, you'd route to a DLT after exhausting retries.</li>
 *   <li><b>Concurrency=3</b>: Spins up 3 consumer threads, one per
 *       partition (matching our 3-partition topic).</li>
 * </ul>
 */
@Configuration
@Slf4j
public class KafkaConsumerConfig {

    @Value("${spring.kafka.bootstrap-servers}")
    private String bootstrapServers;

    @Value("${spring.kafka.consumer.group-id}")
    private String groupId;

    @Bean
    public ConsumerFactory<String, PaymentEvent> paymentEventConsumerFactory() {
        Map<String, Object> props = new HashMap<>();

        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ConsumerConfig.GROUP_ID_CONFIG, groupId);

        // ===== OFFSET MANAGEMENT =====
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false); // Manual commit

        // ===== DESERIALIZATION WITH ERROR HANDLING =====
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, ErrorHandlingDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ErrorHandlingDeserializer.class);
        props.put(ErrorHandlingDeserializer.KEY_DESERIALIZER_CLASS, StringDeserializer.class);
        props.put(ErrorHandlingDeserializer.VALUE_DESERIALIZER_CLASS, JsonDeserializer.class);

        // Trust the PaymentEvent package for deserialization
        props.put(JsonDeserializer.TRUSTED_PACKAGES, "com.paycraft.common.event");
        props.put(JsonDeserializer.USE_TYPE_INFO_HEADERS, true);

        // ===== PERFORMANCE TUNING =====
        props.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, 50);    // Max records per poll
        props.put(ConsumerConfig.MAX_POLL_INTERVAL_MS_CONFIG, 300000); // 5 min max processing time
        props.put(ConsumerConfig.SESSION_TIMEOUT_MS_CONFIG, 30000);    // 30s session timeout
        props.put(ConsumerConfig.HEARTBEAT_INTERVAL_MS_CONFIG, 10000); // 10s heartbeat

        // ===== FETCH TUNING =====
        props.put(ConsumerConfig.FETCH_MIN_BYTES_CONFIG, 1);        // Fetch immediately
        props.put(ConsumerConfig.FETCH_MAX_WAIT_MS_CONFIG, 500);    // Max wait 500ms

        // ===== ISOLATION LEVEL (for exactly-once with transactions) =====
        props.put(ConsumerConfig.ISOLATION_LEVEL_CONFIG, "read_committed");

        log.info("Kafka consumer configured | bootstrapServers={} | groupId={} | autoCommit=false",
                bootstrapServers, groupId);

        return new DefaultKafkaConsumerFactory<>(props);
    }

    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, PaymentEvent>
    paymentEventListenerContainerFactory(
            ConsumerFactory<String, PaymentEvent> consumerFactory) {

        ConcurrentKafkaListenerContainerFactory<String, PaymentEvent> factory =
                new ConcurrentKafkaListenerContainerFactory<>();

        factory.setConsumerFactory(consumerFactory);

        // Manual acknowledgment mode
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.MANUAL_IMMEDIATE);

        // Concurrency = number of partitions for optimal parallelism
        factory.setConcurrency(3);

        // Error handler with retry
        factory.setCommonErrorHandler(kafkaErrorHandler());

        // Enable observation (distributed tracing)
        factory.getContainerProperties().setObservationEnabled(true);

        return factory;
    }

    /**
     * Error handler that retries 3 times with 1-second backoff.
     * After exhausting retries, the message is logged and skipped.
     * In production, you'd configure a DeadLetterPublishingRecoverer here.
     */
    @Bean
    public CommonErrorHandler kafkaErrorHandler() {
        DefaultErrorHandler errorHandler = new DefaultErrorHandler(
                (record, exception) -> {
                    log.error("Message processing failed after retries | topic={} | partition={} | offset={} | error={}",
                            record.topic(), record.partition(), record.offset(),
                            exception.getMessage(), exception);
                    // In production: publish to DLT topic
                },
                new FixedBackOff(1000L, 3L) // 1 second interval, 3 retries
        );

        // Don't retry on deserialization errors (poison pills)
        errorHandler.addNotRetryableExceptions(
                org.apache.kafka.common.errors.SerializationException.class
        );

        return errorHandler;
    }
}
package com.paycraft.payment.kafka.config;

import com.paycraft.common.constant.KafkaTopics;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/**
 * Kafka Topic Configuration.
 * <p>
 * Topics are created programmatically with specific partition counts
 * and replication factors.
 * </p>
 *
 * <h3>Interview Talking Points:</h3>
 * <ul>
 *   <li><b>Partitions</b>: Determines parallelism. More partitions = more
 *       consumer instances can read in parallel. We use 3 partitions
 *       for the payment-events topic.</li>
 *   <li><b>Replication Factor</b>: Number of copies across brokers.
 *       RF=3 means the topic is replicated on 3 brokers for fault tolerance.
 *       (Use RF=1 for local dev with single broker.)</li>
 *   <li><b>min.insync.replicas=2</b>: Combined with acks=all, this ensures
 *       at least 2 replicas must acknowledge a write. If fewer than 2
 *       replicas are in-sync, the producer gets NotEnoughReplicasException.</li>
 *   <li><b>DLT (Dead Letter Topic)</b>: Failed messages are routed here
 *       after exhausting retries. This prevents poison pills from
 *       blocking the consumer.</li>
 *   <li><b>Retry Topic</b>: Intermediate topic for transient failures
 *       before they go to DLT.</li>
 * </ul>
 */
@Configuration
public class KafkaTopicConfig {

    @Bean
    public NewTopic paymentEventsTopic() {
        return TopicBuilder.name(KafkaTopics.PAYMENT_EVENTS)
                .partitions(3)
                .replicas(1) // Use 3 in production with multi-broker setup
                .config("min.insync.replicas", "1") // Use 2 in production
                .config("retention.ms", "604800000") // 7 days retention
                .config("cleanup.policy", "delete")
                .build();
    }

    @Bean
    public NewTopic notificationEventsTopic() {
        return TopicBuilder.name(KafkaTopics.NOTIFICATION_EVENTS)
                .partitions(3)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic auditEventsTopic() {
        return TopicBuilder.name(KafkaTopics.AUDIT_EVENTS)
                .partitions(3)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic paymentEventsDltTopic() {
        return TopicBuilder.name(KafkaTopics.PAYMENT_EVENTS_DLT)
                .partitions(1)
                .replicas(1)
                .config("retention.ms", "2592000000") // 30 days for DLT
                .build();
    }

    @Bean
    public NewTopic paymentEventsRetryTopic() {
        return TopicBuilder.name(KafkaTopics.PAYMENT_EVENTS_RETRY)
                .partitions(3)
                .replicas(1)
                .config("retention.ms", "86400000") // 1 day for retry
                .build();
    }
}
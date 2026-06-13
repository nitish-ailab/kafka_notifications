package com.paycraft.notification.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;

/**
 * Entity to persist notification delivery records.
 */
@Entity
@Table(name = "notification_logs", indexes = {
        @Index(name = "idx_notif_payment", columnList = "paymentId"),
        @Index(name = "idx_notif_channel", columnList = "channel")
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NotificationLog {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(nullable = false)
    private String paymentId;

    @Column(nullable = false)
    private String correlationId;

    @Column(nullable = false)
    private String eventType;

    @Column(nullable = false)
    private String recipientId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private NotificationChannel channel;

    @Column(length = 2000)
    private String messageContent;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private NotificationStatus status;

    private String failureReason;

    /** Kafka metadata for debugging */
    private String kafkaTopic;
    private Integer kafkaPartition;
    private Long kafkaOffset;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;
}
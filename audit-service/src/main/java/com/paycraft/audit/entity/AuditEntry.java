package com.paycraft.audit.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Immutable audit trail entry for compliance and archival.
 * <p>
 * Every payment event is recorded here for regulatory compliance,
 * dispute resolution, and analytics.
 * </p>
 */
@Entity
@Table(name = "audit_entries", indexes = {
        @Index(name = "idx_audit_payment", columnList = "paymentId"),
        @Index(name = "idx_audit_correlation", columnList = "correlationId"),
        @Index(name = "idx_audit_event_type", columnList = "eventType"),
        @Index(name = "idx_audit_created", columnList = "createdAt")
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuditEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    /** Original event ID for deduplication. */
    @Column(nullable = false, unique = true)
    private String eventId;

    @Column(nullable = false)
    private String correlationId;

    @Column(nullable = false)
    private String eventType;

    @Column(nullable = false)
    private String paymentId;

    private String payerId;
    private String payeeId;
    private BigDecimal amount;
    private String currency;
    private String paymentMethod;
    private String statusDescription;
    private String failureReasonCode;

    /** Raw JSON of the original event for full audit trail. */
    @Column(columnDefinition = "TEXT")
    private String rawEventPayload;

    /** Kafka metadata */
    private String kafkaTopic;
    private Integer kafkaPartition;
    private Long kafkaOffset;
    private String kafkaConsumerGroup;

    /** Processing metadata */
    private Long processingTimeMs;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;
}
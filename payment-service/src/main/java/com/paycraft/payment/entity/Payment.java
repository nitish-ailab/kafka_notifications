package com.paycraft.payment.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * JPA entity representing a payment transaction.
 * <p>
 * Uses optimistic locking ({@code @Version}) to handle concurrent updates safely.
 * </p>
 */
@Entity
@Table(name = "payments", indexes = {
        @Index(name = "idx_payment_payer", columnList = "payerId"),
        @Index(name = "idx_payment_status", columnList = "status"),
        @Index(name = "idx_payment_idempotency", columnList = "idempotencyKey", unique = true)
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(nullable = false)
    private String payerId;

    @Column(nullable = false)
    private String payeeId;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false)
    private String paymentMethod;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentStatus status;

    private String statusDescription;

    private String description;

    private String failureReasonCode;

    /** Idempotency key to prevent duplicate payments. */
    @Column(unique = true)
    private String idempotencyKey;

    /** Correlation ID for distributed tracing across services. */
    private String correlationId;

    @Version
    private Long version;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;
}
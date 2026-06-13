package com.paycraft.common.event;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Core domain event published when a payment state changes.
 * <p>
 * This event is the backbone of the async communication between
 * payment-service (producer) and downstream consumers
 * (notification-service, audit-service).
 * </p>
 *
 * <b>Kafka Topic:</b> {@code payment-events}
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaymentEvent {

    /** Unique event identifier for idempotency checks. */
    private String eventId;

    /** Correlation ID propagated across services for distributed tracing. */
    private String correlationId;

    /** The type of event (e.g., PAYMENT_INITIATED, PAYMENT_COMPLETED). */
    private PaymentEventType eventType;

    /** Payment identifier from the source system. */
    private String paymentId;

    /** Payer's user/account identifier. */
    private String payerId;

    /** Payee's user/account identifier. */
    private String payeeId;

    /** Transaction amount. */
    private BigDecimal amount;

    /** ISO 4217 currency code (e.g., USD, EUR). */
    private String currency;

    /** Payment method used (CREDIT_CARD, DEBIT_CARD, BANK_TRANSFER, WALLET). */
    private String paymentMethod;

    /** Human-readable status description. */
    private String statusDescription;

    /** Failure reason code if the payment failed. */
    private String failureReasonCode;

    /** Arbitrary metadata attached to the payment. */
    private Map<String, String> metadata;

    /** Timestamp when the event was created. */
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", timezone = "UTC")
    private Instant timestamp;

    /** Schema version for forward/backward compatibility. */
    @Builder.Default
    private int schemaVersion = 1;

    /**
     * Factory method to create a new event with a fresh eventId and timestamp.
     */
    public static PaymentEvent newEvent(PaymentEventType type, String correlationId) {
        return PaymentEvent.builder()
                .eventId(UUID.randomUUID().toString())
                .correlationId(correlationId)
                .eventType(type)
                .timestamp(Instant.now())
                .build();
    }
}
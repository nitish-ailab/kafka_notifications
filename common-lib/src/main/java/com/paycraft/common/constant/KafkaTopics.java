package com.paycraft.common.constant;

/**
 * Centralized Kafka topic names used across all microservices.
 * <p>
 * Keeping topic names in a shared constant class prevents typos
 * and ensures producer/consumer alignment.
 * </p>
 */
public final class KafkaTopics {

    private KafkaTopics() {
        throw new AssertionError("Utility class — do not instantiate");
    }

    /** Primary topic for all payment lifecycle events. */
    public static final String PAYMENT_EVENTS = "payment-events";

    /** Topic for notification dispatch events. */
    public static final String NOTIFICATION_EVENTS = "notification-events";

    /** Topic for audit/compliance archival events. */
    public static final String AUDIT_EVENTS = "audit-events";

    /** Dead-letter topic for events that failed processing. */
    public static final String PAYMENT_EVENTS_DLT = "payment-events.DLT";

    /** Retry topic for transient failures. */
    public static final String PAYMENT_EVENTS_RETRY = "payment-events.retry";
}
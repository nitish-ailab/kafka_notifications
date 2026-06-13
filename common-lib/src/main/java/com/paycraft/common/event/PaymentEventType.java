package com.paycraft.common.event;

/**
 * Enumeration of all payment lifecycle events published to Kafka.
 */
public enum PaymentEventType {

    /** Payment has been initiated and is pending processing. */
    PAYMENT_INITIATED,

    /** Payment has been validated and is being processed. */
    PAYMENT_PROCESSING,

    /** Payment completed successfully. */
    PAYMENT_COMPLETED,

    /** Payment failed due to business or technical reasons. */
    PAYMENT_FAILED,

    /** Payment was refunded (full or partial). */
    PAYMENT_REFUNDED,

    /** Payment was cancelled before completion. */
    PAYMENT_CANCELLED,

    /** Payment requires manual review (fraud check, compliance). */
    PAYMENT_UNDER_REVIEW
}
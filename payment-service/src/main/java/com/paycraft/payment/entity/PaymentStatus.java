package com.paycraft.payment.entity;

/**
 * Payment lifecycle statuses.
 */
public enum PaymentStatus {
    INITIATED,
    PROCESSING,
    COMPLETED,
    FAILED,
    REFUNDED,
    CANCELLED,
    UNDER_REVIEW
}
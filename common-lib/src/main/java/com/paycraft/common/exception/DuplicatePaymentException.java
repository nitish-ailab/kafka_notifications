package com.paycraft.common.exception;

/**
 * Thrown when a duplicate payment is detected (idempotency violation).
 */
public class DuplicatePaymentException extends RuntimeException {

    private final String idempotencyKey;

    public DuplicatePaymentException(String idempotencyKey) {
        super("Duplicate payment detected for idempotency key: " + idempotencyKey);
        this.idempotencyKey = idempotencyKey;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }
}
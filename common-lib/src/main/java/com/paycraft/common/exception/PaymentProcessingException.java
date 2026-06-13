package com.paycraft.common.exception;

/**
 * Thrown when payment processing encounters a business or technical error.
 */
public class PaymentProcessingException extends RuntimeException {

    private final String errorCode;

    public PaymentProcessingException(String message, String errorCode) {
        super(message);
        this.errorCode = errorCode;
    }

    public PaymentProcessingException(String message, String errorCode, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
    }

    public String getErrorCode() {
        return errorCode;
    }
}
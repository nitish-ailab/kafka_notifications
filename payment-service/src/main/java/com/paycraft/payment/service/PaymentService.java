package com.paycraft.payment.service;

import com.paycraft.common.dto.PaymentRequest;
import com.paycraft.common.dto.PaymentResponse;
import com.paycraft.common.event.PaymentEvent;
import com.paycraft.common.event.PaymentEventType;
import com.paycraft.common.exception.DuplicatePaymentException;
import com.paycraft.common.exception.PaymentNotFoundException;
import com.paycraft.common.exception.PaymentProcessingException;
import com.paycraft.payment.entity.Payment;
import com.paycraft.payment.entity.PaymentStatus;
import com.paycraft.payment.kafka.PaymentEventProducer;
import com.paycraft.payment.mapper.PaymentMapper;
import com.paycraft.payment.repository.PaymentRepository;
import io.micrometer.observation.annotation.Observed;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Core payment business logic.
 * <p>
 * Orchestrates payment creation, validation, persistence, and
 * asynchronous event publishing to Kafka.
 * </p>
 *
 * <h3>Interview Talking Points:</h3>
 * <ul>
 *   <li>Transactional outbox pattern awareness (event published after commit)</li>
 *   <li>Idempotency via idempotency key</li>
 *   <li>Correlation ID propagation for distributed tracing</li>
 *   <li>Separation of concerns: service → producer → Kafka</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final PaymentEventProducer paymentEventProducer;
    private final PaymentMapper paymentMapper;

    /**
     * Initiates a new payment.
     * <p>
     * 1. Generates a correlation ID for distributed tracing.<br/>
     * 2. Checks idempotency to prevent duplicate charges.<br/>
     * 3. Persists the payment entity.<br/>
     * 4. Publishes a PAYMENT_INITIATED event to Kafka asynchronously.
     * </p>
     */
    @Transactional
    @Observed(name = "payment.initiate", contextualName = "initiating-payment")
    public PaymentResponse initiatePayment(PaymentRequest request, String idempotencyKey) {
        String correlationId = UUID.randomUUID().toString();
        log.info("Initiating payment | correlationId={} | payerId={} | amount={} {}",
                correlationId, request.getPayerId(), request.getAmount(), request.getCurrency());

        // Idempotency check
        paymentRepository.findByIdempotencyKey(idempotencyKey)
                .ifPresent(existing -> {
                    log.warn("Duplicate payment detected | idempotencyKey={} | existingPaymentId={}",
                            idempotencyKey, existing.getId());
                    throw new DuplicatePaymentException(idempotencyKey);
                });

        // Build and persist
        Payment payment = paymentMapper.toEntity(request);
        payment.setStatus(PaymentStatus.INITIATED);
        payment.setStatusDescription("Payment initiated and pending processing");
        payment.setIdempotencyKey(idempotencyKey);
        payment.setCorrelationId(correlationId);

        Payment savedPayment = paymentRepository.save(payment);
        log.info("Payment persisted | paymentId={} | correlationId={}", savedPayment.getId(), correlationId);

        // Publish event to Kafka (async, non-blocking)
        publishPaymentEvent(savedPayment, PaymentEventType.PAYMENT_INITIATED);

        return paymentMapper.toResponse(savedPayment);
    }

    /**
     * Processes a payment (simulates gateway interaction).
     */
    @Transactional
    @Observed(name = "payment.process", contextualName = "processing-payment")
    public PaymentResponse processPayment(String paymentId) {
        log.info("Processing payment | paymentId={}", paymentId);

        Payment payment = findPaymentOrThrow(paymentId);
        validateStatusTransition(payment, PaymentStatus.PROCESSING);

        payment.setStatus(PaymentStatus.PROCESSING);
        payment.setStatusDescription("Payment is being processed by the payment gateway");
        Payment updated = paymentRepository.save(payment);

        publishPaymentEvent(updated, PaymentEventType.PAYMENT_PROCESSING);

        // Simulate gateway processing and complete
        return completePayment(paymentId);
    }

    /**
     * Completes a payment after successful gateway processing.
     */
    @Transactional
    @Observed(name = "payment.complete", contextualName = "completing-payment")
    public PaymentResponse completePayment(String paymentId) {
        log.info("Completing payment | paymentId={}", paymentId);

        Payment payment = findPaymentOrThrow(paymentId);

        payment.setStatus(PaymentStatus.COMPLETED);
        payment.setStatusDescription("Payment completed successfully");
        Payment updated = paymentRepository.save(payment);

        publishPaymentEvent(updated, PaymentEventType.PAYMENT_COMPLETED);

        log.info("Payment completed | paymentId={} | correlationId={}", paymentId, payment.getCorrelationId());
        return paymentMapper.toResponse(updated);
    }

    /**
     * Marks a payment as failed.
     */
    @Transactional
    public PaymentResponse failPayment(String paymentId, String reasonCode, String description) {
        log.warn("Failing payment | paymentId={} | reason={}", paymentId, reasonCode);

        Payment payment = findPaymentOrThrow(paymentId);
        payment.setStatus(PaymentStatus.FAILED);
        payment.setStatusDescription(description);
        payment.setFailureReasonCode(reasonCode);
        Payment updated = paymentRepository.save(payment);

        publishPaymentEvent(updated, PaymentEventType.PAYMENT_FAILED);

        return paymentMapper.toResponse(updated);
    }

    /**
     * Refunds a completed payment.
     */
    @Transactional
    @Observed(name = "payment.refund", contextualName = "refunding-payment")
    public PaymentResponse refundPayment(String paymentId) {
        log.info("Refunding payment | paymentId={}", paymentId);

        Payment payment = findPaymentOrThrow(paymentId);
        if (payment.getStatus() != PaymentStatus.COMPLETED) {
            throw new PaymentProcessingException(
                    "Only completed payments can be refunded", "REFUND_NOT_ALLOWED");
        }

        payment.setStatus(PaymentStatus.REFUNDED);
        payment.setStatusDescription("Payment has been refunded");
        Payment updated = paymentRepository.save(payment);

        publishPaymentEvent(updated, PaymentEventType.PAYMENT_REFUNDED);

        return paymentMapper.toResponse(updated);
    }

    /**
     * Retrieves a single payment by ID.
     */
    @Transactional(readOnly = true)
    public PaymentResponse getPayment(String paymentId) {
        return paymentMapper.toResponse(findPaymentOrThrow(paymentId));
    }

    /**
     * Retrieves paginated payments for a payer.
     */
    @Transactional(readOnly = true)
    public Page<PaymentResponse> getPaymentsByPayer(String payerId, Pageable pageable) {
        return paymentRepository.findByPayerId(payerId, pageable)
                .map(paymentMapper::toResponse);
    }

    // ======================== Private Helpers ========================

    private Payment findPaymentOrThrow(String paymentId) {
        return paymentRepository.findById(paymentId)
                .orElseThrow(() -> new PaymentNotFoundException(paymentId));
    }

    private void validateStatusTransition(Payment payment, PaymentStatus targetStatus) {
        // Simple state machine validation
        if (payment.getStatus() == PaymentStatus.COMPLETED ||
                payment.getStatus() == PaymentStatus.FAILED ||
                payment.getStatus() == PaymentStatus.REFUNDED) {
            throw new PaymentProcessingException(
                    String.format("Cannot transition from %s to %s", payment.getStatus(), targetStatus),
                    "INVALID_STATUS_TRANSITION");
        }
    }

    /**
     * Builds and publishes a PaymentEvent to Kafka.
     * <p>
     * The event is published asynchronously. If Kafka is unavailable,
     * the failure is logged but does NOT roll back the transaction.
     * This is a deliberate design choice — in production, you'd use
     * the Transactional Outbox pattern for guaranteed delivery.
     * </p>
     */
    private void publishPaymentEvent(Payment payment, PaymentEventType eventType) {
        PaymentEvent event = PaymentEvent.builder()
                .eventId(UUID.randomUUID().toString())
                .correlationId(payment.getCorrelationId())
                .eventType(eventType)
                .paymentId(payment.getId())
                .payerId(payment.getPayerId())
                .payeeId(payment.getPayeeId())
                .amount(payment.getAmount())
                .currency(payment.getCurrency())
                .paymentMethod(payment.getPaymentMethod())
                .statusDescription(payment.getStatusDescription())
                .failureReasonCode(payment.getFailureReasonCode())
                .timestamp(java.time.Instant.now())
                .build();

        paymentEventProducer.sendPaymentEvent(event);
    }
}
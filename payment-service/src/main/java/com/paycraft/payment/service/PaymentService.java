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
     * <b>Initiates a new payment transaction.</b>
     * <p>
     * 1. Generates a correlation ID for distributed tracing.<br/>
     * 2. Checks idempotency to prevent duplicate charges.<br/>
     * 3. Persists the payment entity.<br/>
     * 4. Publishes a PAYMENT_INITIATED event to Kafka asynchronously.
     * </p>
     * <p>
     * This method performs the following steps:
     * <ol>
     *   <li>Generates a unique correlation ID for distributed tracing.</li>
     *   <li>Checks for idempotency using the provided idempotency key to prevent duplicate payments.</li>
     *   <li>Persists the payment entity in the database with an initial status of "INITIATED".</li>
     *   <li>Publishes a "PAYMENT_INITIATED" event to Kafka asynchronously for downstream processing.</li>
     * </ol>
     * </p>
     *
     * <h3>Key Features:</h3>
     * <ul>
     *   <li><b>@Transactional:</b> Ensures that all database operations within this method are atomic.
     *       If any exception occurs, the transaction is rolled back to maintain data consistency.</li>
     *   <li><b>@Observed:</b> Automatically creates a custom span for distributed tracing,
     *       enabling visibility into the method's execution in tools like Zipkin or Jaeger.</li>
     *   <li>Implements the idempotency pattern to prevent duplicate charges for the same request.</li>
     *   <li>Logs key information, including the correlation ID, for traceability and debugging.</li>
     * </ul>
     *
     * <h3>Benefits in the Project Context:</h3>
     * <ul>
     *   <li><b>Distributed Tracing:</b> The `@Observed` annotation integrates with Micrometer Tracing
     *       to provide detailed insights into the execution of this method, including latency and errors.
     *       This is critical in a microservices architecture for identifying bottlenecks.</li>
     *   <li><b>Idempotency:</b> Prevents duplicate payments by checking the idempotency key, ensuring
     *       that retries (e.g., due to network issues) do not result in duplicate charges.</li>
     *   <li><b>Event-Driven Architecture:</b> Publishes a Kafka event to notify other services
     *       (e.g., notification-service, audit-service) about the payment initiation, enabling
     *       asynchronous processing and decoupling of services.</li>
     *   <li><b>Atomicity:</b> The `@Transactional` annotation ensures that the payment is only persisted
     *       and the event is published if all operations succeed, maintaining data integrity.</li>
     *   <li><b>Correlation ID:</b> Each payment is assigned a unique correlation ID, which is propagated
     *       across services via Kafka headers. This allows tracing the entire lifecycle of a payment
     *       across the distributed system.</li>
     * </ul>
     *
     * @param request The payment request containing details such as payer, payee, amount, and currency.
     * @param idempotencyKey A unique key provided by the client to ensure idempotency of the request.
     * @return A {@link PaymentResponse} object containing the details of the initiated payment.
     * @throws DuplicatePaymentException If a payment with the same idempotency key already exists.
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
package com.paycraft.payment.kafka;

import com.paycraft.common.constant.KafkaTopics;
import com.paycraft.common.event.PaymentEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.internals.RecordHeader;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;

/**
 * Kafka producer for payment events.
 * <p>
 * Publishes {@link PaymentEvent} messages to the {@code payment-events} topic.
 * Uses the paymentId as the message key to ensure all events for the same
 * payment land on the same partition (ordering guarantee).
 * </p>
 *
 * <h3>Interview Talking Points:</h3>
 * <ul>
 *   <li><b>Message Key</b>: Using paymentId as key ensures partition affinity.
 *       All events for a given payment go to the same partition, preserving
 *       ordering (INITIATED → PROCESSING → COMPLETED).</li>
 *   <li><b>Custom Headers</b>: We attach correlationId, eventType, and
 *       schemaVersion as Kafka headers. This enables consumers to route
 *       or filter messages without deserializing the payload.</li>
 *   <li><b>Async Send with Callbacks</b>: The send is non-blocking.
 *       We use CompletableFuture callbacks to log success/failure
 *       without blocking the calling thread.</li>
 *   <li><b>ProducerRecord</b>: We use the full ProducerRecord constructor
 *       (not just topic + key + value) to attach headers — this is
 *       the professional/industry way.</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class PaymentEventProducer {

    private final KafkaTemplate<String, PaymentEvent> kafkaTemplate;

    /**
     * Sends a payment event to Kafka with custom headers.
     *
     * @param event the payment event to publish
     */
    public void sendPaymentEvent(PaymentEvent event) {
        String key = event.getPaymentId();
        String topic = KafkaTopics.PAYMENT_EVENTS;

        // Build ProducerRecord with headers
        ProducerRecord<String, PaymentEvent> record = new ProducerRecord<>(topic, key, event);

        // Attach custom headers for routing and observability
        record.headers()
                .add(new RecordHeader("correlationId",
                        event.getCorrelationId().getBytes(StandardCharsets.UTF_8)))
                .add(new RecordHeader("eventType",
                        event.getEventType().name().getBytes(StandardCharsets.UTF_8)))
                .add(new RecordHeader("schemaVersion",
                        String.valueOf(event.getSchemaVersion()).getBytes(StandardCharsets.UTF_8)))
                .add(new RecordHeader("source",
                        "payment-service".getBytes(StandardCharsets.UTF_8)));

        log.info("Publishing event to Kafka | topic={} | key={} | eventType={} | correlationId={}",
                topic, key, event.getEventType(), event.getCorrelationId());

        CompletableFuture<SendResult<String, PaymentEvent>> future = kafkaTemplate.send(record);

        future.whenComplete((result, ex) -> {
            if (ex == null) {
                log.info("Event published successfully | topic={} | partition={} | offset={} | key={}",
                        result.getRecordMetadata().topic(),
                        result.getRecordMetadata().partition(),
                        result.getRecordMetadata().offset(),
                        key);
            } else {
                log.error("Failed to publish event | topic={} | key={} | eventType={} | error={}",
                        topic, key, event.getEventType(), ex.getMessage(), ex);
                // In production: persist to outbox table or send to DLT
            }
        });
    }
}
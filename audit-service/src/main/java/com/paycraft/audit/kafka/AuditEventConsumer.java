package com.paycraft.audit.kafka;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.paycraft.common.constant.KafkaTopics;
import com.paycraft.common.event.PaymentEvent;
import com.paycraft.audit.entity.AuditEntry;
import com.paycraft.audit.repository.AuditEntryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Kafka consumer for audit/compliance logging.
 *
 * <h3>Interview Talking Points:</h3>
 * <ul>
 *   <li><b>Idempotent Consumer Pattern</b>: Before processing, we check
 *       if the eventId already exists in the database. This handles
 *       redeliveries gracefully (at-least-once → effectively-once).</li>
 *   <li><b>Raw Event Storage</b>: We store the raw JSON payload alongside
 *       structured fields. This is critical for compliance — you need
 *       the exact message as received.</li>
 *   <li><b>Processing Time Tracking</b>: We measure and store how long
 *       each event took to process. This is useful for SLA monitoring.</li>
 *   <li><b>Different Consumer Group</b>: audit-group vs notification-group.
 *       Both consume from the same topic independently. This is the
 *       pub/sub pattern in Kafka.</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AuditEventConsumer {

    private final AuditEntryRepository auditEntryRepository;
    private final ObjectMapper objectMapper;

    @KafkaListener(
            topics = KafkaTopics.PAYMENT_EVENTS,
            groupId = "${spring.kafka.consumer.group-id}",
            containerFactory = "auditEventListenerContainerFactory"
    )
    @Transactional
    public void consumeForAudit(
            ConsumerRecord<String, PaymentEvent> record,
            Acknowledgment acknowledgment) {

        long startTime = System.currentTimeMillis();
        PaymentEvent event = record.value();

        log.info("Audit consumer received event | topic={} | partition={} | offset={} | eventType={} | eventId={}",
                record.topic(), record.partition(), record.offset(),
                event.getEventType(), event.getEventId());

        // ===== IDEMPOTENT CONSUMER CHECK =====
        if (auditEntryRepository.existsByEventId(event.getEventId())) {
            log.warn("Duplicate event detected, skipping | eventId={} | correlationId={}",
                    event.getEventId(), event.getCorrelationId());
            acknowledgment.acknowledge();
            return;
        }

        try {
            // Serialize raw event for compliance archival
            String rawPayload = serializeEvent(event);

            AuditEntry auditEntry = AuditEntry.builder()
                    .eventId(event.getEventId())
                    .correlationId(event.getCorrelationId())
                    .eventType(event.getEventType().name())
                    .paymentId(event.getPaymentId())
                    .payerId(event.getPayerId())
                    .payeeId(event.getPayeeId())
                    .amount(event.getAmount())
                    .currency(event.getCurrency())
                    .paymentMethod(event.getPaymentMethod())
                    .statusDescription(event.getStatusDescription())
                    .failureReasonCode(event.getFailureReasonCode())
                    .rawEventPayload(rawPayload)
                    .kafkaTopic(record.topic())
                    .kafkaPartition(record.partition())
                    .kafkaOffset(record.offset())
                    .kafkaConsumerGroup("audit-group")
                    .processingTimeMs(System.currentTimeMillis() - startTime)
                    .build();

            auditEntryRepository.save(auditEntry);

            acknowledgment.acknowledge();
            log.info("Audit entry persisted | eventId={} | paymentId={} | processingTimeMs={}",
                    event.getEventId(), event.getPaymentId(),
                    System.currentTimeMillis() - startTime);

        } catch (Exception ex) {
            log.error("Failed to persist audit entry | eventId={} | error={}",
                    event.getEventId(), ex.getMessage(), ex);
            throw ex; // Let error handler retry
        }
    }

    private String serializeEvent(PaymentEvent event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            log.warn("Failed to serialize event to JSON | eventId={}", event.getEventId(), e);
            return "SERIALIZATION_FAILED";
        }
    }
}
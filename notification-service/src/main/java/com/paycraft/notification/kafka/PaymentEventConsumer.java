package com.paycraft.notification.kafka;

import com.paycraft.common.constant.KafkaTopics;
import com.paycraft.common.event.PaymentEvent;
import com.paycraft.common.event.PaymentEventType;
import com.paycraft.notification.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * Kafka consumer that listens for payment events and dispatches notifications.
 *
 * <h3>Interview Talking Points:</h3>
 * <ul>
 *   <li><b>@KafkaListener</b>: Declarative consumer binding. The
 *       containerFactory references our custom config with manual ack.</li>
 *   <li><b>ConsumerRecord</b>: We use the full ConsumerRecord (not just
 *       the payload) to access headers, partition, offset, and key.
 *       This is the professional approach.</li>
 *   <li><b>Manual Acknowledgment</b>: We call ack.acknowledge() only
 *       after successful processing. If processing fails, the message
 *       is retried (at-least-once semantics).</li>
 *   <li><b>Header Extraction</b>: We read correlationId from Kafka
 *       headers for distributed tracing continuity.</li>
 *   <li><b>Idempotent Consumer</b>: We check if the notification was
 *       already sent for this eventId to handle redeliveries.</li>
 *   <li><b>Event Routing</b>: Different event types trigger different
 *       notification templates (e.g., COMPLETED → success email,
 *       FAILED → failure alert).</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class PaymentEventConsumer {

    private final NotificationService notificationService;

    @KafkaListener(
            topics = KafkaTopics.PAYMENT_EVENTS,
            groupId = "${spring.kafka.consumer.group-id}",
            containerFactory = "paymentEventListenerContainerFactory"
    )
    public void consumePaymentEvent(
            ConsumerRecord<String, PaymentEvent> record,
            Acknowledgment acknowledgment) {

        PaymentEvent event = record.value();
        String correlationId = extractHeader(record, "correlationId").orElse("unknown");

        log.info("Received payment event | topic={} | partition={} | offset={} | key={} | eventType={} | correlationId={}",
                record.topic(),
                record.partition(),
                record.offset(),
                record.key(),
                event.getEventType(),
                correlationId);

        try {
            // Route to appropriate notification handler based on event type
            routeEvent(event, record);

            // Acknowledge the message (commit offset)
            acknowledgment.acknowledge();
            log.info("Event processed and acknowledged | eventId={} | correlationId={}",
                    event.getEventId(), correlationId);

        } catch (Exception ex) {
            log.error("Error processing payment event | eventId={} | correlationId={} | error={}",
                    event.getEventId(), correlationId, ex.getMessage(), ex);
            // Don't acknowledge — message will be retried by error handler
            throw ex;
        }
    }

    /**
     * Routes events to the appropriate notification handler.
     */
    private void routeEvent(PaymentEvent event, ConsumerRecord<String, PaymentEvent> record) {
        switch (event.getEventType()) {
            case PAYMENT_INITIATED:
                notificationService.sendPaymentInitiatedNotification(event, record);
                break;
            case PAYMENT_COMPLETED:
                notificationService.sendPaymentCompletedNotification(event, record);
                break;
            case PAYMENT_FAILED:
                notificationService.sendPaymentFailedNotification(event, record);
                break;
            case PAYMENT_REFUNDED:
                notificationService.sendPaymentRefundedNotification(event, record);
                break;
            default:
                log.debug("No notification configured for eventType={}", event.getEventType());
        }
    }

    /**
     * Extracts a header value from a Kafka ConsumerRecord.
     */
    private Optional<String> extractHeader(ConsumerRecord<?, ?> record, String headerName) {
        Header header = record.headers().lastHeader(headerName);
        if (header != null) {
            return Optional.of(new String(header.value(), StandardCharsets.UTF_8));
        }
        return Optional.empty();
    }
}
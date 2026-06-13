package com.paycraft.notification.service;

import com.paycraft.common.event.PaymentEvent;
import com.paycraft.notification.entity.NotificationChannel;
import com.paycraft.notification.entity.NotificationLog;
import com.paycraft.notification.entity.NotificationStatus;
import com.paycraft.notification.repository.NotificationLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service that handles notification dispatch for different payment events.
 * <p>
 * In production, this would integrate with email providers (SendGrid, SES),
 * SMS gateways (Twilio), and push notification services (Firebase).
 * For this project, we simulate the dispatch and persist the log.
 * </p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationService {

    private final NotificationLogRepository notificationLogRepository;

    @Transactional
    public void sendPaymentInitiatedNotification(PaymentEvent event,
                                                  ConsumerRecord<String, PaymentEvent> record) {
        String message = String.format(
                "Payment of %s %s has been initiated. Payment ID: %s. " +
                        "You will be notified once the payment is processed.",
                event.getAmount(), event.getCurrency(), event.getPaymentId());

        persistNotification(event, record, NotificationChannel.EMAIL, message);
        persistNotification(event, record, NotificationChannel.IN_APP, message);

        log.info("Payment initiated notifications sent | paymentId={} | payerId={}",
                event.getPaymentId(), event.getPayerId());
    }

    @Transactional
    public void sendPaymentCompletedNotification(PaymentEvent event,
                                                  ConsumerRecord<String, PaymentEvent> record) {
        String message = String.format(
                "Payment of %s %s has been completed successfully! " +
                        "Payment ID: %s. Thank you for your transaction.",
                event.getAmount(), event.getCurrency(), event.getPaymentId());

        persistNotification(event, record, NotificationChannel.EMAIL, message);
        persistNotification(event, record, NotificationChannel.SMS, message);
        persistNotification(event, record, NotificationChannel.PUSH_NOTIFICATION, message);

        log.info("Payment completed notifications sent | paymentId={} | payerId={} | payeeId={}",
                event.getPaymentId(), event.getPayerId(), event.getPayeeId());
    }

    @Transactional
    public void sendPaymentFailedNotification(PaymentEvent event,
                                               ConsumerRecord<String, PaymentEvent> record) {
        String message = String.format(
                "Payment of %s %s has failed. Payment ID: %s. " +
                        "Reason: %s. Please try again or contact support.",
                event.getAmount(), event.getCurrency(), event.getPaymentId(),
                event.getStatusDescription());

        persistNotification(event, record, NotificationChannel.EMAIL, message);
        persistNotification(event, record, NotificationChannel.PUSH_NOTIFICATION, message);

        log.warn("Payment failed notifications sent | paymentId={} | payerId={} | reason={}",
                event.getPaymentId(), event.getPayerId(), event.getFailureReasonCode());
    }

    @Transactional
    public void sendPaymentRefundedNotification(PaymentEvent event,
                                                 ConsumerRecord<String, PaymentEvent> record) {
        String message = String.format(
                "A refund of %s %s has been processed for Payment ID: %s. " +
                        "The amount will be credited to your account within 5-7 business days.",
                event.getAmount(), event.getCurrency(), event.getPaymentId());

        persistNotification(event, record, NotificationChannel.EMAIL, message);
        persistNotification(event, record, NotificationChannel.SMS, message);

        log.info("Payment refunded notifications sent | paymentId={} | payerId={}",
                event.getPaymentId(), event.getPayerId());
    }

    /**
     * Persists a notification log with Kafka metadata.
     */
    private void persistNotification(PaymentEvent event,
                                     ConsumerRecord<String, PaymentEvent> record,
                                     NotificationChannel channel,
                                     String messageContent) {
        NotificationLog notifLog = NotificationLog.builder()
                .paymentId(event.getPaymentId())
                .correlationId(event.getCorrelationId())
                .eventType(event.getEventType().name())
                .recipientId(event.getPayerId())
                .channel(channel)
                .messageContent(messageContent)
                .status(NotificationStatus.SENT) // Simulated as sent
                .kafkaTopic(record.topic())
                .kafkaPartition(record.partition())
                .kafkaOffset(record.offset())
                .build();

        notificationLogRepository.save(notifLog);
        log.debug("Notification persisted | channel={} | paymentId={} | eventType={}",
                channel, event.getPaymentId(), event.getEventType());
    }
}
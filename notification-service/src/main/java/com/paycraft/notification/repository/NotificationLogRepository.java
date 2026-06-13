package com.paycraft.notification.repository;

import com.paycraft.notification.entity.NotificationLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface NotificationLogRepository extends JpaRepository<NotificationLog, String> {

    List<NotificationLog> findByPaymentId(String paymentId);

    List<NotificationLog> findByCorrelationId(String correlationId);
}
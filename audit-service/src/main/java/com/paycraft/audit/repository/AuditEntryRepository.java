package com.paycraft.audit.repository;

import com.paycraft.audit.entity.AuditEntry;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AuditEntryRepository extends JpaRepository<AuditEntry, String> {

    /** For idempotent consumer — check if event was already processed. */
    Optional<AuditEntry> findByEventId(String eventId);

    boolean existsByEventId(String eventId);

    List<AuditEntry> findByPaymentIdOrderByCreatedAtAsc(String paymentId);

    List<AuditEntry> findByCorrelationIdOrderByCreatedAtAsc(String correlationId);

    Page<AuditEntry> findByEventType(String eventType, Pageable pageable);
}
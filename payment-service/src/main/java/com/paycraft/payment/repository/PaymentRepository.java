package com.paycraft.payment.repository;

import com.paycraft.payment.entity.Payment;
import com.paycraft.payment.entity.PaymentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, String> {

    Optional<Payment> findByIdempotencyKey(String idempotencyKey);

    Page<Payment> findByPayerId(String payerId, Pageable pageable);

    Page<Payment> findByStatus(PaymentStatus status, Pageable pageable);

    @Query("SELECT p FROM Payment p WHERE p.payerId = :payerId AND p.createdAt BETWEEN :from AND :to")
    List<Payment> findByPayerIdAndDateRange(
            @Param("payerId") String payerId,
            @Param("from") Instant from,
            @Param("to") Instant to);

    @Query("SELECT p FROM Payment p WHERE p.status = :status AND p.updatedAt < :cutoff")
    List<Payment> findStalePayments(
            @Param("status") PaymentStatus status,
            @Param("cutoff") Instant cutoff);
}
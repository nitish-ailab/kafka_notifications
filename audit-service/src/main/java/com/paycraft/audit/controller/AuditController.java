package com.paycraft.audit.controller;

import com.paycraft.audit.entity.AuditEntry;
import com.paycraft.audit.repository.AuditEntryRepository;
import com.paycraft.common.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * REST controller for querying audit trail.
 */
@RestController
@RequestMapping("/api/v1/audit")
@RequiredArgsConstructor
@Slf4j
public class AuditController {

    private final AuditEntryRepository auditEntryRepository;

    @GetMapping("/payment/{paymentId}")
    public ResponseEntity<ApiResponse<List<AuditEntry>>> getAuditTrail(
            @PathVariable String paymentId) {
        log.info("GET /api/v1/audit/payment/{}", paymentId);
        List<AuditEntry> entries = auditEntryRepository
                .findByPaymentIdOrderByCreatedAtAsc(paymentId);
        return ResponseEntity.ok(ApiResponse.success(entries));
    }

    @GetMapping("/correlation/{correlationId}")
    public ResponseEntity<ApiResponse<List<AuditEntry>>> getByCorrelationId(
            @PathVariable String correlationId) {
        log.info("GET /api/v1/audit/correlation/{}", correlationId);
        List<AuditEntry> entries = auditEntryRepository
                .findByCorrelationIdOrderByCreatedAtAsc(correlationId);
        return ResponseEntity.ok(ApiResponse.success(entries));
    }
}
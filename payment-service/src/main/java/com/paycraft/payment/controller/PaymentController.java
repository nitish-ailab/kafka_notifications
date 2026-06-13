package com.paycraft.payment.controller;

import com.paycraft.common.dto.ApiResponse;
import com.paycraft.common.dto.PaymentRequest;
import com.paycraft.common.dto.PaymentResponse;
import com.paycraft.payment.service.PaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * REST controller for payment operations.
 * <p>
 * Follows RESTful conventions with proper HTTP status codes,
 * content negotiation, and OpenAPI documentation.
 * </p>
 *
 * <h3>Interview Talking Points:</h3>
 * <ul>
 *   <li>Idempotency via X-Idempotency-Key header</li>
 *   <li>Proper HTTP status codes (201 for creation, 200 for queries)</li>
 *   <li>Pagination support via Spring Data Pageable</li>
 *   <li>Bean validation on request bodies</li>
 *   <li>OpenAPI/Swagger documentation</li>
 *   <li>Structured API responses</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/payments")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "Payment API", description = "Payment processing endpoints")
public class PaymentController {

    private final PaymentService paymentService;

    @PostMapping
    @Operation(summary = "Initiate a new payment",
            description = "Creates a new payment and publishes PAYMENT_INITIATED event to Kafka")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "201", description = "Payment initiated successfully"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "409", description = "Duplicate payment (idempotency key conflict)"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400", description = "Invalid request body")
    })
    public ResponseEntity<ApiResponse<PaymentResponse>> initiatePayment(
            @Valid @RequestBody PaymentRequest request,
            @RequestHeader(value = "X-Idempotency-Key") String idempotencyKey) {

        log.info("POST /api/v1/payments | idempotencyKey={}", idempotencyKey);
        PaymentResponse response = paymentService.initiatePayment(request, idempotencyKey);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(response, "Payment initiated successfully"));
    }

    @PostMapping("/{paymentId}/process")
    @Operation(summary = "Process a payment",
            description = "Moves payment to PROCESSING and then COMPLETED state")
    public ResponseEntity<ApiResponse<PaymentResponse>> processPayment(
            @PathVariable String paymentId) {

        log.info("POST /api/v1/payments/{}/process", paymentId);
        PaymentResponse response = paymentService.processPayment(paymentId);
        return ResponseEntity.ok(ApiResponse.success(response, "Payment processed successfully"));
    }

    @PostMapping("/{paymentId}/refund")
    @Operation(summary = "Refund a completed payment")
    public ResponseEntity<ApiResponse<PaymentResponse>> refundPayment(
            @PathVariable String paymentId) {

        log.info("POST /api/v1/payments/{}/refund", paymentId);
        PaymentResponse response = paymentService.refundPayment(paymentId);
        return ResponseEntity.ok(ApiResponse.success(response, "Payment refunded successfully"));
    }

    @GetMapping("/{paymentId}")
    @Operation(summary = "Get payment by ID")
    public ResponseEntity<ApiResponse<PaymentResponse>> getPayment(
            @PathVariable String paymentId) {

        log.info("GET /api/v1/payments/{}", paymentId);
        PaymentResponse response = paymentService.getPayment(paymentId);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @GetMapping
    @Operation(summary = "Get payments by payer ID",
            description = "Returns paginated list of payments for a given payer")
    public ResponseEntity<ApiResponse<Page<PaymentResponse>>> getPaymentsByPayer(
            @RequestParam String payerId,
            @PageableDefault(size = 20, sort = "createdAt") Pageable pageable) {

        log.info("GET /api/v1/payments?payerId={}", payerId);
        Page<PaymentResponse> page = paymentService.getPaymentsByPayer(payerId, pageable);
        return ResponseEntity.ok(ApiResponse.success(page));
    }
}
package com.paycraft.gateway.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

/**
 * Fallback controller for circuit breaker scenarios.
 * <p>
 * When a downstream service is unavailable, the gateway routes
 * to these fallback endpoints instead of returning a raw error.
 * </p>
 */
@RestController
@RequestMapping("/fallback")
public class GatewayFallbackController {

    @GetMapping("/payment")
    public ResponseEntity<Map<String, Object>> paymentFallback() {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of(
                        "success", false,
                        "message", "Payment service is currently unavailable. Please try again later.",
                        "errorCode", "SERVICE_UNAVAILABLE",
                        "timestamp", Instant.now().toString()
                ));
    }

    @GetMapping("/notification")
    public ResponseEntity<Map<String, Object>> notificationFallback() {
        return serviceUnavailable("Notification service is currently unavailable. Please try again later.");
    }

    @GetMapping("/audit")
    public ResponseEntity<Map<String, Object>> auditFallback() {
        return serviceUnavailable("Audit service is currently unavailable. Please try again later.");
    }

    private ResponseEntity<Map<String, Object>> serviceUnavailable(String message) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of(
                        "success", false,
                        "message", message,
                        "errorCode", "SERVICE_UNAVAILABLE",
                        "timestamp", Instant.now().toString()
                ));
    }
}

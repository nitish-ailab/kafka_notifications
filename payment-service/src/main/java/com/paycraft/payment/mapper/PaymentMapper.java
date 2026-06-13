package com.paycraft.payment.mapper;

import com.paycraft.common.dto.PaymentRequest;
import com.paycraft.common.dto.PaymentResponse;
import com.paycraft.payment.entity.Payment;
import org.springframework.stereotype.Component;

/**
 * Maps between Payment entity and DTOs.
 * <p>
 * In a larger project, you'd use MapStruct here. For this project,
 * manual mapping keeps things transparent and interview-friendly.
 * </p>
 */
@Component
public class PaymentMapper {

    public Payment toEntity(PaymentRequest request) {
        return Payment.builder()
                .payerId(request.getPayerId())
                .payeeId(request.getPayeeId())
                .amount(request.getAmount())
                .currency(request.getCurrency())
                .paymentMethod(request.getPaymentMethod())
                .description(request.getDescription())
                .build();
    }

    public PaymentResponse toResponse(Payment payment) {
        return PaymentResponse.builder()
                .paymentId(payment.getId())
                .payerId(payment.getPayerId())
                .payeeId(payment.getPayeeId())
                .amount(payment.getAmount())
                .currency(payment.getCurrency())
                .paymentMethod(payment.getPaymentMethod())
                .status(payment.getStatus().name())
                .statusDescription(payment.getStatusDescription())
                .description(payment.getDescription())
                .createdAt(payment.getCreatedAt())
                .updatedAt(payment.getUpdatedAt())
                .build();
    }
}
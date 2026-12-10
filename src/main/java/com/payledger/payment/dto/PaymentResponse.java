package com.payledger.payment.dto;

import com.payledger.payment.Payment;
import com.payledger.payment.PaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PaymentResponse(UUID id, UUID fromAccountId, UUID toAccountId,
                              BigDecimal amount, String currency,
                              PaymentStatus status, Instant createdAt) {

    public static PaymentResponse from(Payment payment) {
        return new PaymentResponse(payment.getId(), payment.getFromAccountId(), payment.getToAccountId(),
                payment.getAmount(), payment.getCurrency(), payment.getStatus(), payment.getCreatedAt());
    }
}
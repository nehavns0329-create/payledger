package com.payledger.event;

import com.payledger.payment.dto.PaymentResponse;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PaymentCreatedEvent(UUID paymentId, UUID fromAccountId, UUID toAccountId,
                                  BigDecimal amount, String currency, Instant occurredAt) {

    public static PaymentCreatedEvent from(PaymentResponse payment) {
        return new PaymentCreatedEvent(payment.id(), payment.fromAccountId(), payment.toAccountId(),
                payment.amount(), payment.currency(), payment.createdAt());
    }

    public String toJson() {
        return String.format(
                "{\"paymentId\":\"%s\",\"fromAccountId\":\"%s\",\"toAccountId\":\"%s\",\"amount\":%s,\"currency\":\"%s\",\"occurredAt\":\"%s\"}",
                paymentId, fromAccountId, toAccountId, amount.toPlainString(), currency, occurredAt);
    }
}
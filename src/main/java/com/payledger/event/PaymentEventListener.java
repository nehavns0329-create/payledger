package com.payledger.event;

import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class PaymentEventListener {

    @KafkaListener(topics = PaymentEventPublisher.TOPIC)
    public void onPaymentCreated(String message) {
        log.info("Received payment event: {}", message);
    }
}
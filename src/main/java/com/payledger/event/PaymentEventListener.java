package com.payledger.event;

import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PaymentEventListener {

    private final PaymentEventProcessor processor;

    @KafkaListener(topics = PaymentEventPublisher.TOPIC)
    public void onMessage(ConsumerRecord<String, String> record) {
        processor.process("payment-notifications", record.key(), record.value());
    }
}
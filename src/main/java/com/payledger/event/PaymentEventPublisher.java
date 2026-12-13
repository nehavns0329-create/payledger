package com.payledger.event;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentEventPublisher {

    public static final String TOPIC = "payment.created";

    private final KafkaTemplate<String, String> kafkaTemplate;

    public void publish(PaymentCreatedEvent event) {
        kafkaTemplate.send(TOPIC, event.paymentId().toString(), event.toJson())
                .whenComplete((result, error) -> {
                    if (error != null) {
                        log.error("Failed to publish payment event {}", event.paymentId(), error);
                    } else {
                        log.info("Published payment event key={} partition={} offset={}",
                                event.paymentId(),
                                result.getRecordMetadata().partition(),
                                result.getRecordMetadata().offset());
                    }
                });
    }
}
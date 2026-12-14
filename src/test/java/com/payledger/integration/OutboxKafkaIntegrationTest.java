package com.payledger.integration;

import com.payledger.event.ProcessedEventRepository;
import com.payledger.outbox.OutboxEvent;
import com.payledger.outbox.OutboxEventRepository;
import com.payledger.outbox.OutboxStatus;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.kafka.core.KafkaTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Duration;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.slf4j.LoggerFactory;
import org.testcontainers.containers.output.Slf4jLogConsumer;

@SpringBootTest
@Testcontainers
class OutboxKafkaIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16");

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer("apache/kafka:3.8.0")
            .withLogConsumer(new Slf4jLogConsumer(LoggerFactory.getLogger("kafka-container")));

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private ProcessedEventRepository processedEventRepository;

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Test
    void outboxEventIsPublishedToKafkaAndConsumed() {
        UUID paymentId = UUID.randomUUID();
        OutboxEvent saved = outboxEventRepository.save(
                OutboxEvent.pending("PAYMENT", paymentId, "payment.created", "{\"amount\":10}"));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            OutboxEvent reloaded = outboxEventRepository.findById(saved.getId()).orElseThrow();
            assertEquals(OutboxStatus.PUBLISHED, reloaded.getStatus());
            assertTrue(processedEventRepository.existsById("payment-notifications:" + paymentId));
        });
    }

    @Test
    void poisonMessageEndsUpInDeadLetterTopic() throws Exception {
        String key = "poison-" + UUID.randomUUID();
        kafkaTemplate.send("payment.created", key, "{\"fail\":true}").get(10, TimeUnit.SECONDS);

        Properties props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID());
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());

        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props)) {
            consumer.subscribe(List.of("payment.created.DLT"));

            await().pollInSameThread().atMost(Duration.ofSeconds(40)).until(() -> {
                for (ConsumerRecord<String, String> r : consumer.poll(Duration.ofMillis(500))) {
                    if (key.equals(r.key())) {
                        return true;
                    }
                }
                return false;
            });
        }

        assertFalse(processedEventRepository.existsById("payment-notifications:" + key));
    }
}
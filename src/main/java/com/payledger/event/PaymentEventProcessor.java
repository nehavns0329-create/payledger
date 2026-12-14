package com.payledger.event;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentEventProcessor {

    private final ProcessedEventRepository processedEventRepository;

    @Transactional
    public void process(String consumerName, String eventKey, String payload) {
        String id = consumerName + ":" + eventKey;

        if (processedEventRepository.existsById(id)) {
            log.info("Duplicate event {} skipped", id);
            return;
        }
        // Demo only: lets us simulate a failing message
        if (payload.contains("\"fail\":true")) {
            log.warn("Processing failed for event {}", eventKey);
            throw new IllegalStateException("Simulated failure for event " + eventKey);
        }
        // Real work would go here (send an email or SMS). We only log it.
        log.info("Processing payment event {}: {}", eventKey, payload);

        processedEventRepository.save(new ProcessedEvent(id));
    }
}
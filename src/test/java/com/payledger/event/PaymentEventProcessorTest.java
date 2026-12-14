package com.payledger.event;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.assertThrows;

@ExtendWith(MockitoExtension.class)
class PaymentEventProcessorTest {

    @Mock
    private ProcessedEventRepository repository;

    @InjectMocks
    private PaymentEventProcessor processor;

    @Test
    void processesNewEventAndRemembersIt() {
        when(repository.existsById("c:k1")).thenReturn(false);

        processor.process("c", "k1", "{}");

        verify(repository).save(any(ProcessedEvent.class));
    }

    @Test
    void skipsDuplicateEvent() {
        when(repository.existsById("c:k1")).thenReturn(true);

        processor.process("c", "k1", "{}");

        verify(repository, never()).save(any());
    }
    @Test
    void failsAndDoesNotRememberEventWhenProcessingFails() {
        assertThrows(IllegalStateException.class,
                () -> processor.process("c", "k2", "{\"fail\":true}"));

        verify(repository, never()).save(any());
    }
}
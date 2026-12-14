package com.payledger.payment;

import com.payledger.payment.dto.BulkPaymentResult;
import com.payledger.payment.dto.PaymentResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BulkPaymentServiceTest {

    private static final UUID FROM = UUID.randomUUID();
    private static final UUID TO = UUID.randomUUID();
    private static final String HEADER = "fromAccountId,toAccountId,amount,currency\n";

    @Mock
    private PaymentService paymentService;

    @InjectMocks
    private BulkPaymentService bulkPaymentService;

    private InputStream csv(String content) {
        return new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void reportsEachRowSeparately() throws Exception {
        String file = HEADER
                + FROM + "," + TO + ",10.00,INR\n"
                + "not-a-uuid," + TO + ",5.00,INR\n"
                + FROM + "," + TO + ",99999.00,INR\n";

        PaymentResponse ok = new PaymentResponse(UUID.randomUUID(), FROM, TO,
                new BigDecimal("10.00"), "INR", PaymentStatus.COMPLETED, Instant.now());
        when(paymentService.transfer(eq("bulk-b1-1"), any())).thenReturn(ok);
        when(paymentService.transfer(eq("bulk-b1-3"), any()))
                .thenThrow(new IllegalStateException("Insufficient funds"));

        BulkPaymentResult result = bulkPaymentService.process("b1", csv(file));

        assertEquals(3, result.total());
        assertEquals(1, result.succeeded());
        assertEquals(2, result.failed());
        assertEquals("SUCCESS", result.rows().get(0).status());
        assertEquals(ok.id(), result.rows().get(0).paymentId());
        assertEquals("FAILED", result.rows().get(1).status());
        assertTrue(result.rows().get(1).error().contains("invalid value"));
        assertEquals("FAILED", result.rows().get(2).status());
        assertEquals("Insufficient funds", result.rows().get(2).error());
        verify(paymentService, never()).transfer(eq("bulk-b1-2"), any());
    }

    @Test
    void rejectsFileWithWrongHeader() {
        assertThrows(IllegalArgumentException.class,
                () -> bulkPaymentService.process("b1", csv("a,b,c\n1,2,3\n")));
    }

    @Test
    void rejectsZeroAndTooPreciseAmountsWithoutCallingService() throws Exception {
        String file = HEADER
                + FROM + "," + TO + ",0.00,INR\n"
                + FROM + "," + TO + ",10.005,INR\n";

        BulkPaymentResult result = bulkPaymentService.process("b2", csv(file));

        assertEquals(2, result.failed());
        verifyNoInteractions(paymentService);
    }
}
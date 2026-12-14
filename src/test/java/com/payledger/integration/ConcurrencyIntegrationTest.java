package com.payledger.integration;

import com.payledger.account.AccountService;
import com.payledger.account.dto.AccountResponse;
import com.payledger.account.dto.CreateAccountRequest;
import com.payledger.payment.PaymentRepository;
import com.payledger.payment.PaymentService;
import com.payledger.payment.dto.CreatePaymentRequest;
import com.payledger.payment.dto.PaymentResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Testcontainers
class ConcurrencyIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16");

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer("apache/kafka:3.8.0");

    @Autowired
    private AccountService accountService;

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private PaymentRepository paymentRepository;

    private static final BigDecimal HUNDRED = new BigDecimal("100.00");
    private static final BigDecimal THOUSAND = new BigDecimal("1000.00");

    private record Outcome(List<PaymentResponse> successes, List<Throwable> failures) {
    }

    @Test
    void concurrentTransfersNeverCreateOrLoseMoney() throws Exception {
        AccountResponse sender = accountService.create(
                new CreateAccountRequest("Sender", THOUSAND, "INR"));
        AccountResponse receiver = accountService.create(
                new CreateAccountRequest("Receiver", new BigDecimal("0.00"), "INR"));

        int threads = 20;
        Outcome outcome = runConcurrently(threads, () -> paymentService.transfer(
                "conc-" + UUID.randomUUID(),
                new CreatePaymentRequest(sender.id(), receiver.id(), HUNDRED, "INR")));

        int ok = outcome.successes().size();
        System.out.println(">>> Concurrent transfers: succeeded=" + ok
                + ", rejected=" + outcome.failures().size());
        outcome.failures().forEach(f -> System.out.println(">>>   rejected with: " + f.getClass().getSimpleName()));

        BigDecimal senderBalance = accountService.get(sender.id()).balance();
        BigDecimal receiverBalance = accountService.get(receiver.id()).balance();
        BigDecimal moved = HUNDRED.multiply(BigDecimal.valueOf(ok));

        assertEquals(threads, ok + outcome.failures().size());
        assertTrue(ok >= 1 && ok <= 10, "between 1 and 10 transfers can succeed, got " + ok);
        assertEquals(0, THOUSAND.subtract(moved).compareTo(senderBalance), "sender balance");
        assertEquals(0, moved.compareTo(receiverBalance), "receiver balance");
        assertEquals(0, THOUSAND.compareTo(senderBalance.add(receiverBalance)), "total money must not change");
        assertTrue(senderBalance.signum() >= 0, "balance must never go negative");
        assertEquals(ok, countPaymentsFrom(sender.id()), "one payment row per successful transfer");
    }

    @Test
    void sameIdempotencyKeyCreatesExactlyOnePayment() throws Exception {
        AccountResponse sender = accountService.create(
                new CreateAccountRequest("Sender2", THOUSAND, "INR"));
        AccountResponse receiver = accountService.create(
                new CreateAccountRequest("Receiver2", new BigDecimal("0.00"), "INR"));

        String key = "same-key-" + UUID.randomUUID();
        CreatePaymentRequest request = new CreatePaymentRequest(sender.id(), receiver.id(), HUNDRED, "INR");

        Outcome outcome = runConcurrently(10, () -> paymentService.transfer(key, request));

        System.out.println(">>> Same key x10: succeeded=" + outcome.successes().size()
                + ", rejected=" + outcome.failures().size());
        outcome.failures().forEach(f -> System.out.println(">>>   rejected with: " + f.getClass().getSimpleName()));

        assertFalse(outcome.successes().isEmpty(), "at least one request must succeed");
        long distinctPaymentIds = outcome.successes().stream().map(PaymentResponse::id).distinct().count();
        assertEquals(1, distinctPaymentIds, "every success must return the same payment");
        assertEquals(1, countPaymentsFrom(sender.id()), "exactly one payment row");
        assertEquals(0, new BigDecimal("900.00").compareTo(accountService.get(sender.id()).balance()));
        assertEquals(0, HUNDRED.compareTo(accountService.get(receiver.id()).balance()));
    }

    private long countPaymentsFrom(UUID accountId) {
        return paymentRepository.findAll().stream()
                .filter(p -> p.getFromAccountId().equals(accountId))
                .count();
    }

    private Outcome runConcurrently(int threads, Supplier<PaymentResponse> call) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<PaymentResponse>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                go.await();
                return call.get();
            }));
        }

        ready.await();
        go.countDown();

        List<PaymentResponse> successes = new ArrayList<>();
        List<Throwable> failures = new ArrayList<>();
        for (Future<PaymentResponse> future : futures) {
            try {
                successes.add(future.get(60, TimeUnit.SECONDS));
            } catch (ExecutionException e) {
                failures.add(e.getCause());
            }
        }
        pool.shutdown();
        return new Outcome(successes, failures);
    }
}
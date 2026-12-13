package com.payledger.payment;

import com.payledger.account.Account;
import com.payledger.account.AccountRepository;
import com.payledger.common.AccountNotFoundException;
import com.payledger.common.InsufficientFundsException;
import com.payledger.common.InvalidPaymentException;
import com.payledger.common.PaymentNotFoundException;
import com.payledger.event.PaymentCreatedEvent;                   // NEW (Edit A)
import com.payledger.event.PaymentEventPublisher;                 // NEW (Edit A)
import com.payledger.ledger.EntryType;
import com.payledger.ledger.LedgerEntry;
import com.payledger.ledger.LedgerEntryRepository;
import com.payledger.outbox.OutboxEvent;                          // NEW (Edit A)
import com.payledger.outbox.OutboxEventRepository;                // NEW (Edit A)
import com.payledger.payment.dto.CreatePaymentRequest;
import com.payledger.payment.dto.PaymentResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PaymentService {

    private final AccountRepository accountRepository;
    private final PaymentRepository paymentRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final OutboxEventRepository outboxEventRepository;    // NEW (Edit B)

    @Transactional
    public PaymentResponse transfer(String idempotencyKey, CreatePaymentRequest request) {
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 100) {
            throw new InvalidPaymentException("Idempotency-Key must be between 1 and 100 characters");
        }

        // 1. Idempotency: a repeated key returns the original result, moves no money, creates no event
        Optional<Payment> existing = paymentRepository.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return PaymentResponse.from(existing.get());
        }

        // 2. Business validation
        if (request.fromAccountId().equals(request.toAccountId())) {
            throw new InvalidPaymentException("Source and destination accounts must be different");
        }
        Account from = accountRepository.findById(request.fromAccountId())
                .orElseThrow(() -> new AccountNotFoundException(request.fromAccountId()));
        Account to = accountRepository.findById(request.toAccountId())
                .orElseThrow(() -> new AccountNotFoundException(request.toAccountId()));

        String currency = request.currency().toUpperCase();
        if (!from.getCurrency().equals(currency) || !to.getCurrency().equals(currency)) {
            throw new InvalidPaymentException("Currency mismatch");
        }
        if (from.getBalance().compareTo(request.amount()) < 0) {
            throw new InsufficientFundsException(from.getId());
        }

        // 3. Move the money (optimistic locking via @Version guards concurrent updates)
        from.setBalance(from.getBalance().subtract(request.amount()));
        to.setBalance(to.getBalance().add(request.amount()));

        // 4. Record the payment
        Payment payment = new Payment();
        payment.setIdempotencyKey(idempotencyKey);
        payment.setFromAccountId(from.getId());
        payment.setToAccountId(to.getId());
        payment.setAmount(request.amount());
        payment.setCurrency(currency);
        payment.setStatus(PaymentStatus.COMPLETED);
        payment = paymentRepository.save(payment);

        // 5. Double-entry ledger: one debit and one credit of the same amount
        ledgerEntryRepository.save(entry(payment, from.getId(), EntryType.DEBIT));
        ledgerEntryRepository.save(entry(payment, to.getId(), EntryType.CREDIT));

        // 6. Outbox: the event is saved in the SAME transaction as the payment      // NEW (Edit C)
        PaymentResponse response = PaymentResponse.from(payment);                    // NEW (Edit C)
        outboxEventRepository.save(OutboxEvent.pending(                              // NEW (Edit C)
                "PAYMENT", payment.getId(), PaymentEventPublisher.TOPIC,             // NEW (Edit C)
                PaymentCreatedEvent.from(response).toJson()));                       // NEW (Edit C)

        return response;                                                             // CHANGED (Edit C)
    }

    @Transactional(readOnly = true)
    public PaymentResponse get(UUID id) {
        return paymentRepository.findById(id)
                .map(PaymentResponse::from)
                .orElseThrow(() -> new PaymentNotFoundException(id));
    }

    private LedgerEntry entry(Payment payment, UUID accountId, EntryType type) {
        LedgerEntry entry = new LedgerEntry();
        entry.setPaymentId(payment.getId());
        entry.setAccountId(accountId);
        entry.setEntryType(type);
        entry.setAmount(payment.getAmount());
        return entry;
    }
}
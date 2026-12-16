package com.payledger.payment;

import com.payledger.account.Account;
import com.payledger.account.AccountCache;
import com.payledger.account.AccountRepository;
import com.payledger.common.AccountNotFoundException;
import com.payledger.common.InsufficientFundsException;
import com.payledger.common.InvalidPaymentException;
import com.payledger.ledger.EntryType;
import com.payledger.ledger.LedgerEntry;
import com.payledger.ledger.LedgerEntryRepository;
import com.payledger.outbox.OutboxEvent;
import com.payledger.outbox.OutboxEventRepository;
import com.payledger.payment.dto.CreatePaymentRequest;
import com.payledger.payment.dto.PaymentResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock
    AccountRepository accountRepository;

    @Mock
    PaymentRepository paymentRepository;

    @Mock
    LedgerEntryRepository ledgerEntryRepository;

    @Mock
    OutboxEventRepository outboxEventRepository;

    @Mock
    AccountCache accountCache;

    @InjectMocks
    PaymentService paymentService;

    private Account account(UUID id, String balance, String currency) {
        Account account = new Account();
        account.setId(id);
        account.setBalance(new BigDecimal(balance));
        account.setCurrency(currency);
        return account;
    }

    @Test
    void transfersMoneyAndWritesDebitAndCreditEntries() {
        UUID fromId = UUID.randomUUID();
        UUID toId = UUID.randomUUID();
        Account from = account(fromId, "1000.00", "INR");
        Account to = account(toId, "500.00", "INR");

        when(paymentRepository.findByIdempotencyKey("k1")).thenReturn(Optional.empty());
        when(accountRepository.findById(fromId)).thenReturn(Optional.of(from));
        when(accountRepository.findById(toId)).thenReturn(Optional.of(to));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        PaymentResponse response = paymentService.transfer("k1",
                new CreatePaymentRequest(fromId, toId, new BigDecimal("250.00"), "inr"));

        assertEquals(PaymentStatus.COMPLETED, response.status());
        assertEquals(new BigDecimal("750.00"), from.getBalance());
        assertEquals(new BigDecimal("750.00"), to.getBalance());

        ArgumentCaptor<LedgerEntry> captor = ArgumentCaptor.forClass(LedgerEntry.class);
        verify(ledgerEntryRepository, times(2)).save(captor.capture());
        List<LedgerEntry> entries = captor.getAllValues();
        assertEquals(EntryType.DEBIT, entries.get(0).getEntryType());
        assertEquals(fromId, entries.get(0).getAccountId());
        assertEquals(EntryType.CREDIT, entries.get(1).getEntryType());
        assertEquals(toId, entries.get(1).getAccountId());
        assertEquals(new BigDecimal("250.00"), entries.get(0).getAmount());
        assertEquals(new BigDecimal("250.00"), entries.get(1).getAmount());

        ArgumentCaptor<OutboxEvent> outboxCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventRepository).save(outboxCaptor.capture());
        assertEquals("payment.created", outboxCaptor.getValue().getEventType());
        assertEquals(response.id(), outboxCaptor.getValue().getAggregateId());

        verify(accountCache).evictAfterCommit(fromId, toId);
    }

    @Test
    void returnsOriginalPaymentWhenIdempotencyKeyWasAlreadyUsed() {
        Payment existing = new Payment();
        existing.setId(UUID.randomUUID());
        existing.setStatus(PaymentStatus.COMPLETED);
        when(paymentRepository.findByIdempotencyKey("k1")).thenReturn(Optional.of(existing));

        PaymentResponse response = paymentService.transfer("k1",
                new CreatePaymentRequest(UUID.randomUUID(), UUID.randomUUID(), new BigDecimal("10.00"), "INR"));

        assertEquals(existing.getId(), response.id());
        verifyNoInteractions(accountRepository, ledgerEntryRepository, outboxEventRepository);
        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    void rejectsTransferWhenBalanceIsTooLow() {
        UUID fromId = UUID.randomUUID();
        UUID toId = UUID.randomUUID();
        when(paymentRepository.findByIdempotencyKey("k1")).thenReturn(Optional.empty());
        when(accountRepository.findById(fromId)).thenReturn(Optional.of(account(fromId, "100.00", "INR")));
        when(accountRepository.findById(toId)).thenReturn(Optional.of(account(toId, "0.00", "INR")));

        assertThrows(InsufficientFundsException.class, () -> paymentService.transfer("k1",
                new CreatePaymentRequest(fromId, toId, new BigDecimal("500.00"), "INR")));

        verify(paymentRepository, never()).save(any(Payment.class));
        verifyNoInteractions(ledgerEntryRepository, outboxEventRepository);
    }

    @Test
    void rejectsTransferToTheSameAccount() {
        UUID id = UUID.randomUUID();
        when(paymentRepository.findByIdempotencyKey("k1")).thenReturn(Optional.empty());

        assertThrows(InvalidPaymentException.class, () -> paymentService.transfer("k1",
                new CreatePaymentRequest(id, id, new BigDecimal("10.00"), "INR")));

        verifyNoInteractions(accountRepository, ledgerEntryRepository, outboxEventRepository);
    }

    @Test
    void rejectsCurrencyMismatch() {
        UUID fromId = UUID.randomUUID();
        UUID toId = UUID.randomUUID();
        when(paymentRepository.findByIdempotencyKey("k1")).thenReturn(Optional.empty());
        when(accountRepository.findById(fromId)).thenReturn(Optional.of(account(fromId, "100.00", "INR")));
        when(accountRepository.findById(toId)).thenReturn(Optional.of(account(toId, "100.00", "INR")));

        assertThrows(InvalidPaymentException.class, () -> paymentService.transfer("k1",
                new CreatePaymentRequest(fromId, toId, new BigDecimal("10.00"), "USD")));

        verifyNoInteractions(ledgerEntryRepository, outboxEventRepository);
    }

    @Test
    void throwsWhenSourceAccountDoesNotExist() {
        UUID fromId = UUID.randomUUID();
        UUID toId = UUID.randomUUID();
        when(paymentRepository.findByIdempotencyKey("k1")).thenReturn(Optional.empty());
        when(accountRepository.findById(fromId)).thenReturn(Optional.empty());

        assertThrows(AccountNotFoundException.class, () -> paymentService.transfer("k1",
                new CreatePaymentRequest(fromId, toId, new BigDecimal("10.00"), "INR")));
    }

    @Test
    void rejectsBlankIdempotencyKey() {
        assertThrows(InvalidPaymentException.class, () -> paymentService.transfer("  ",
                new CreatePaymentRequest(UUID.randomUUID(), UUID.randomUUID(), new BigDecimal("10.00"), "INR")));

        verifyNoInteractions(accountRepository, paymentRepository, ledgerEntryRepository, outboxEventRepository);
    }
}
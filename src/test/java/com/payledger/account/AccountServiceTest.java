package com.payledger.account;

import com.payledger.account.dto.AccountResponse;
import com.payledger.account.dto.CreateAccountRequest;
import com.payledger.common.AccountNotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    @Mock
    AccountRepository accountRepository;

    @InjectMocks
    AccountService accountService;

    @Test
    void createsAccountWithUppercaseCurrency() {
        when(accountRepository.save(any(Account.class))).thenAnswer(inv -> inv.getArgument(0));

        AccountResponse response = accountService.create(
                new CreateAccountRequest("Asha", new BigDecimal("100.00"), "inr"));

        assertEquals("INR", response.currency());
        assertEquals(new BigDecimal("100.00"), response.balance());
        assertTrue(response.accountNumber().startsWith("PL"));
    }

    @Test
    void throwsWhenAccountDoesNotExist() {
        UUID id = UUID.randomUUID();
        when(accountRepository.findById(id)).thenReturn(Optional.empty());

        assertThrows(AccountNotFoundException.class, () -> accountService.get(id));
    }
}
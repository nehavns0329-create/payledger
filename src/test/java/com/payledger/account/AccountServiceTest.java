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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    @Mock
    AccountRepository accountRepository;

    @Mock
    AccountCache accountCache;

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
        when(accountCache.find(id)).thenReturn(Optional.empty());
        when(accountRepository.findById(id)).thenReturn(Optional.empty());

        assertThrows(AccountNotFoundException.class, () -> accountService.get(id));
    }

    @Test
    void returnsCachedAccountWithoutTouchingDatabase() {
        UUID id = UUID.randomUUID();
        AccountResponse cached = new AccountResponse(id, "PL1234567890", "Asha", new BigDecimal("50.00"), "INR");
        when(accountCache.find(id)).thenReturn(Optional.of(cached));

        AccountResponse response = accountService.get(id);

        assertEquals(cached, response);
        verifyNoInteractions(accountRepository);
    }

    @Test
    void fillsCacheOnMiss() {
        UUID id = UUID.randomUUID();
        Account account = new Account();
        account.setId(id);
        account.setHolderName("Asha");
        account.setAccountNumber("PL1234567890");
        account.setBalance(new BigDecimal("50.00"));
        account.setCurrency("INR");
        when(accountCache.find(id)).thenReturn(Optional.empty());
        when(accountRepository.findById(id)).thenReturn(Optional.of(account));

        AccountResponse response = accountService.get(id);

        assertEquals(new BigDecimal("50.00"), response.balance());
        verify(accountCache).put(response);
    }
}
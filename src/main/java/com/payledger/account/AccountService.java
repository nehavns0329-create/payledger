package com.payledger.account;

import com.payledger.account.dto.AccountResponse;
import com.payledger.account.dto.CreateAccountRequest;
import com.payledger.common.AccountNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

@Service
@RequiredArgsConstructor
public class AccountService {

    private final AccountRepository accountRepository;
    private final AccountCache accountCache;

    @Transactional
    public AccountResponse create(CreateAccountRequest request) {
        Account account = new Account();
        account.setHolderName(request.holderName());
        account.setAccountNumber("PL" + ThreadLocalRandom.current().nextLong(1_000_000_000L, 9_999_999_999L));
        account.setBalance(request.openingBalance());
        account.setOpeningBalance(request.openingBalance());
        account.setCurrency(request.currency().toUpperCase());
        return AccountResponse.from(accountRepository.save(account));
    }

    // Cache-aside: Redis first, database on a miss, then store the result for a short TTL.
    @Transactional(readOnly = true)
    public AccountResponse get(UUID id) {
        return accountCache.find(id).orElseGet(() -> {
            AccountResponse response = accountRepository.findById(id)
                    .map(AccountResponse::from)
                    .orElseThrow(() -> new AccountNotFoundException(id));
            accountCache.put(response);
            return response;
        });
    }
}
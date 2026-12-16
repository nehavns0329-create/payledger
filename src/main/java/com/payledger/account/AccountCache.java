package com.payledger.account;

import com.payledger.account.dto.AccountResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class AccountCache {

    private static final String PREFIX = "account:";

    private final StringRedisTemplate redis;

    @Value("${payledger.cache.account-ttl-seconds}")
    private long ttlSeconds;

    public Optional<AccountResponse> find(UUID id) {
        try {
            Map<Object, Object> entries = redis.opsForHash().entries(PREFIX + id);
            if (entries.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(new AccountResponse(
                    UUID.fromString((String) entries.get("id")),
                    (String) entries.get("accountNumber"),
                    (String) entries.get("holderName"),
                    new BigDecimal((String) entries.get("balance")),
                    (String) entries.get("currency")));
        } catch (RuntimeException e) {
            log.warn("Account cache unavailable, reading from database: {}", e.getMessage());
            return Optional.empty();
        }
    }

    public void put(AccountResponse account) {
        try {
            String key = PREFIX + account.id();
            redis.opsForHash().putAll(key, Map.of(
                    "id", account.id().toString(),
                    "accountNumber", account.accountNumber(),
                    "holderName", account.holderName(),
                    "balance", account.balance().toPlainString(),
                    "currency", account.currency()));
            redis.expire(key, Duration.ofSeconds(ttlSeconds));
        } catch (RuntimeException e) {
            log.warn("Could not write account to cache: {}", e.getMessage());
        }
    }

    public void evict(UUID id) {
        try {
            redis.delete(PREFIX + id);
        } catch (RuntimeException e) {
            log.warn("Could not evict account from cache: {}", e.getMessage());
        }
    }

    // Evict only after the DB transaction commits, so a concurrent read can't re-cache the old balance.
    public void evictAfterCommit(UUID... ids) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    for (UUID id : ids) {
                        evict(id);
                    }
                }
            });
        } else {
            for (UUID id : ids) {
                evict(id);
            }
        }
    }
}
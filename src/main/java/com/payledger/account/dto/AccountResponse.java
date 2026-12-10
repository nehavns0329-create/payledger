package com.payledger.account.dto;

import com.payledger.account.Account;

import java.math.BigDecimal;
import java.util.UUID;

public record AccountResponse(UUID id, String accountNumber, String holderName,
                              BigDecimal balance, String currency) {

    public static AccountResponse from(Account account) {
        return new AccountResponse(account.getId(), account.getAccountNumber(),
                account.getHolderName(), account.getBalance(), account.getCurrency());
    }
}
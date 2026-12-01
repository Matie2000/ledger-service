package dev.yefymovych.ledger.web.dto;

import java.math.BigDecimal;
import java.time.Instant;

import dev.yefymovych.ledger.domain.Account;

public record AccountResponse(Long id, String ownerName, String currency, BigDecimal balance,
                              boolean external, Instant createdAt) {

    public static AccountResponse from(Account account) {
        return new AccountResponse(account.getId(), account.getOwnerName(), account.getCurrency(),
                account.getBalance(), account.isSystemAccount(), account.getCreatedAt());
    }
}

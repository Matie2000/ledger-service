package dev.yefymovych.ledger.service;

import java.math.BigDecimal;
import java.util.Objects;

import dev.yefymovych.ledger.domain.Money;
import dev.yefymovych.ledger.domain.Transfer;

/**
 * A validated, normalised request to move money. Building one checks the amount and
 * tidies the description, so two requests that mean the same thing compare as equal
 * when we decide whether an Idempotency-Key is being replayed or misused.
 */
public record TransferCommand(Long fromAccountId, Long toAccountId, BigDecimal amount,
                              String currency, String description) {

    public TransferCommand {
        Objects.requireNonNull(fromAccountId, "fromAccountId");
        Objects.requireNonNull(toAccountId, "toAccountId");
        Objects.requireNonNull(currency, "currency");
        amount = Money.positive(amount);
        description = (description == null || description.isBlank()) ? null : description.trim();
    }

    /** True when an already stored transfer was created from exactly this request. */
    public boolean describes(Transfer transfer) {
        return fromAccountId.equals(transfer.getFromAccountId())
                && toAccountId.equals(transfer.getToAccountId())
                && amount.compareTo(transfer.getAmount()) == 0
                && currency.equals(transfer.getCurrency())
                && Objects.equals(description, transfer.getDescription());
    }
}

package dev.yefymovych.ledger.web.dto;

import java.math.BigDecimal;
import java.time.Instant;

import dev.yefymovych.ledger.domain.Transfer;

public record TransferResponse(Long id, Long fromAccountId, Long toAccountId, BigDecimal amount,
                               String currency, String description, String idempotencyKey, Instant createdAt) {

    public static TransferResponse from(Transfer transfer) {
        return new TransferResponse(transfer.getId(), transfer.getFromAccountId(), transfer.getToAccountId(),
                transfer.getAmount(), transfer.getCurrency(), transfer.getDescription(),
                transfer.getIdempotencyKey(), transfer.getCreatedAt());
    }
}

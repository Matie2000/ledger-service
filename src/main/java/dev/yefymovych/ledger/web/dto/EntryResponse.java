package dev.yefymovych.ledger.web.dto;

import java.math.BigDecimal;
import java.time.Instant;

import dev.yefymovych.ledger.domain.EntryDirection;
import dev.yefymovych.ledger.domain.LedgerEntry;

public record EntryResponse(Long id, Long transferId, EntryDirection direction, BigDecimal amount,
                            Long counterpartyAccountId, Instant createdAt) {

    public static EntryResponse from(LedgerEntry entry) {
        return new EntryResponse(entry.getId(), entry.getTransferId(), entry.getDirection(), entry.getAmount(),
                entry.getCounterpartyAccountId(), entry.getCreatedAt());
    }
}

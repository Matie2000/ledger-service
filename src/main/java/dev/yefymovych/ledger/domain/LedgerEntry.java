package dev.yefymovych.ledger.domain;

import java.math.BigDecimal;
import java.time.Instant;

import org.hibernate.annotations.Immutable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * One side of a transfer. A transfer always has exactly two entries (one DEBIT, one CREDIT).
 * Entries are append-only: @Immutable makes Hibernate refuse to issue UPDATEs for them,
 * and the application has no code path that deletes them.
 */
@Entity
@Immutable
@Table(name = "ledger_entries")
public class LedgerEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "transfer_id", nullable = false)
    private Long transferId;

    @Column(name = "account_id", nullable = false)
    private Long accountId;

    /** The other account of the transfer, stored so a statement needs no extra join. */
    @Column(name = "counterparty_account_id", nullable = false)
    private Long counterpartyAccountId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 6)
    private EntryDirection direction;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected LedgerEntry() {
        // required by JPA
    }

    public LedgerEntry(Long transferId, Long accountId, Long counterpartyAccountId,
                       EntryDirection direction, BigDecimal amount, Instant createdAt) {
        this.transferId = transferId;
        this.accountId = accountId;
        this.counterpartyAccountId = counterpartyAccountId;
        this.direction = direction;
        this.amount = amount;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public Long getTransferId() {
        return transferId;
    }

    public Long getAccountId() {
        return accountId;
    }

    public Long getCounterpartyAccountId() {
        return counterpartyAccountId;
    }

    public EntryDirection getDirection() {
        return direction;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

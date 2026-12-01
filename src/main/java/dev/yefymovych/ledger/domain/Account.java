package dev.yefymovych.ledger.domain;

import java.math.BigDecimal;
import java.time.Instant;

import dev.yefymovych.ledger.error.InsufficientFundsException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "accounts")
public class Account {

    public static final String EXTERNAL_NAME = "EXTERNAL";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "owner_name", nullable = false, length = 100)
    private String ownerName;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal balance;

    /** True only for the per-currency EXTERNAL account that represents the outside world. */
    @Column(name = "system_account", nullable = false)
    private boolean systemAccount;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Account() {
        // required by JPA
    }

    public Account(String ownerName, String currency, Instant createdAt) {
        this.ownerName = ownerName;
        this.currency = currency;
        this.balance = Money.ZERO;
        this.systemAccount = false;
        this.createdAt = createdAt;
    }

    /** Takes money out. Only the EXTERNAL account is allowed to end up below zero. */
    public void debit(BigDecimal amount) {
        if (!systemAccount && balance.compareTo(amount) < 0) {
            throw new InsufficientFundsException(id, balance, amount);
        }
        balance = balance.subtract(amount);
    }

    public void credit(BigDecimal amount) {
        balance = balance.add(amount);
    }

    public Long getId() {
        return id;
    }

    public String getOwnerName() {
        return ownerName;
    }

    public String getCurrency() {
        return currency;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public boolean isSystemAccount() {
        return systemAccount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

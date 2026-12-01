package dev.yefymovych.ledger.repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import dev.yefymovych.ledger.domain.Account;
import jakarta.persistence.LockModeType;

public interface AccountRepository extends JpaRepository<Account, Long> {

    /**
     * SELECT ... FOR UPDATE on a single account row. Must be called inside a transaction;
     * the lock is held until that transaction commits or rolls back.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.id = :id")
    Optional<Account> findByIdForUpdate(@Param("id") Long id);

    Optional<Account> findBySystemAccountTrueAndCurrency(String currency);

    boolean existsBySystemAccountTrueAndCurrency(String currency);

    /** Aggregate: sum of all balances per currency (EXTERNAL included). */
    @Query("select new dev.yefymovych.ledger.repository.CurrencyTotal(a.currency, sum(a.balance)) "
            + "from Account a group by a.currency")
    List<CurrencyTotal> sumBalancesByCurrency();

    /**
     * Accounts whose stored balance differs from credits minus debits recomputed from the entries.
     * Should always be empty; a non-empty result means the ledger is corrupt.
     */
    @Query("select a.id from Account a where a.balance <> "
            + "(coalesce((select sum(e.amount) from LedgerEntry e where e.accountId = a.id "
            + "and e.direction = dev.yefymovych.ledger.domain.EntryDirection.CREDIT), 0) "
            + "- coalesce((select sum(e.amount) from LedgerEntry e where e.accountId = a.id "
            + "and e.direction = dev.yefymovych.ledger.domain.EntryDirection.DEBIT), 0)) "
            + "order by a.id")
    List<Long> findAccountIdsWithBalanceNotMatchingEntries();
}

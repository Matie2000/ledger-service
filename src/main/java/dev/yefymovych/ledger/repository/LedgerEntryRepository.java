package dev.yefymovych.ledger.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import dev.yefymovych.ledger.domain.EntryDirection;
import dev.yefymovych.ledger.domain.LedgerEntry;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {

    /** One statement page; the caller passes a Pageable sorted by id descending. */
    Page<LedgerEntry> findByAccountId(Long accountId, Pageable pageable);

    List<LedgerEntry> findByTransferIdOrderById(Long transferId);

    long countByAccountIdIn(Collection<Long> accountIds);

    /** Aggregate: total of all entries with the given direction, per currency of the entry's account. */
    @Query("select new dev.yefymovych.ledger.repository.CurrencyTotal(a.currency, sum(e.amount)) "
            + "from LedgerEntry e, Account a where e.accountId = a.id and e.direction = :direction "
            + "group by a.currency")
    List<CurrencyTotal> sumByDirectionAndCurrency(@Param("direction") EntryDirection direction);
}

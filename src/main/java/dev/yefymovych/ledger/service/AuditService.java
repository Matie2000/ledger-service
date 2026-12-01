package dev.yefymovych.ledger.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import dev.yefymovych.ledger.domain.EntryDirection;
import dev.yefymovych.ledger.domain.Money;
import dev.yefymovych.ledger.repository.AccountRepository;
import dev.yefymovych.ledger.repository.CurrencyTotal;
import dev.yefymovych.ledger.repository.LedgerEntryRepository;

@Service
public class AuditService {

    private final AccountRepository accountRepository;
    private final LedgerEntryRepository ledgerEntryRepository;

    public AuditService(AccountRepository accountRepository, LedgerEntryRepository ledgerEntryRepository) {
        this.accountRepository = accountRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
    }

    /**
     * Double-entry sanity check, computed with aggregate queries only (no rows are loaded).
     *
     * <p>REPEATABLE_READ gives all the queries one consistent snapshot. At the default
     * READ_COMMITTED a transfer committing between two of the queries would make the
     * report show a difference that never existed.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public TrialBalanceReport trialBalance() {
        Map<String, BigDecimal> balances = toMap(accountRepository.sumBalancesByCurrency());
        Map<String, BigDecimal> debits = toMap(ledgerEntryRepository.sumByDirectionAndCurrency(EntryDirection.DEBIT));
        Map<String, BigDecimal> credits = toMap(ledgerEntryRepository.sumByDirectionAndCurrency(EntryDirection.CREDIT));

        Set<String> currencies = new TreeSet<>(balances.keySet());
        currencies.addAll(debits.keySet());
        currencies.addAll(credits.keySet());

        Map<String, CurrencyTrialBalance> rows = new TreeMap<>();
        for (String currency : currencies) {
            BigDecimal totalBalance = balances.getOrDefault(currency, Money.ZERO);
            BigDecimal totalDebits = debits.getOrDefault(currency, Money.ZERO);
            BigDecimal totalCredits = credits.getOrDefault(currency, Money.ZERO);
            // compareTo, not equals: 0.00 and 0 are the same amount for BigDecimal.compareTo only.
            boolean balanced = totalBalance.compareTo(BigDecimal.ZERO) == 0
                    && totalDebits.compareTo(totalCredits) == 0;
            rows.put(currency, new CurrencyTrialBalance(currency, totalBalance, totalDebits, totalCredits, balanced));
        }

        List<Long> inconsistent = accountRepository.findAccountIdsWithBalanceNotMatchingEntries();
        boolean allBalanced = inconsistent.isEmpty() && rows.values().stream().allMatch(CurrencyTrialBalance::balanced);
        return new TrialBalanceReport(allBalanced, List.copyOf(rows.values()), inconsistent);
    }

    private static Map<String, BigDecimal> toMap(List<CurrencyTotal> totals) {
        return totals.stream().collect(Collectors.toMap(CurrencyTotal::currency, CurrencyTotal::total));
    }
}

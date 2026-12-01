package dev.yefymovych.ledger.service;

import java.util.List;

/**
 * @param balanced                true when every currency is balanced and no account disagrees with its entries
 * @param inconsistentAccountIds  accounts whose stored balance differs from credits minus debits
 */
public record TrialBalanceReport(boolean balanced, List<CurrencyTrialBalance> currencies,
                                 List<Long> inconsistentAccountIds) {
}

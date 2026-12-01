package dev.yefymovych.ledger.service;

import java.math.BigDecimal;

/**
 * @param totalBalance sum of every account balance in this currency, EXTERNAL included (must be 0.00)
 * @param totalDebits  sum of all DEBIT entries
 * @param totalCredits sum of all CREDIT entries (must equal totalDebits)
 */
public record CurrencyTrialBalance(String currency, BigDecimal totalBalance, BigDecimal totalDebits,
                                   BigDecimal totalCredits, boolean balanced) {
}

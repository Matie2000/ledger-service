package dev.yefymovych.ledger.repository;

import java.math.BigDecimal;

/** Result row of the per-currency aggregate queries. */
public record CurrencyTotal(String currency, BigDecimal total) {
}

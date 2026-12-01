package dev.yefymovych.ledger.service;

import java.math.BigDecimal;

/** Amount and optional description of a deposit or withdrawal (the account fixes the rest). */
public record TransferCommandInput(BigDecimal amount, String description) {
}

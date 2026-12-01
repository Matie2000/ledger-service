package dev.yefymovych.ledger.service;

import dev.yefymovych.ledger.domain.Transfer;

/**
 * @param created true if this call moved the money, false if it was a replay of an earlier request
 */
public record TransferResult(Transfer transfer, boolean created) {
}

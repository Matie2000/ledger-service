package dev.yefymovych.ledger.error;

import java.math.BigDecimal;

public class InsufficientFundsException extends BusinessRuleException {

    public InsufficientFundsException(Long accountId, BigDecimal balance, BigDecimal requested) {
        super("INSUFFICIENT_FUNDS",
                "insufficient funds: account " + accountId + " has " + balance + ", requested " + requested);
    }
}

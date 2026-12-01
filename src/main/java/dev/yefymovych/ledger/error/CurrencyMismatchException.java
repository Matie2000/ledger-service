package dev.yefymovych.ledger.error;

public class CurrencyMismatchException extends BusinessRuleException {

    public CurrencyMismatchException(String message) {
        super("CURRENCY_MISMATCH", message);
    }
}

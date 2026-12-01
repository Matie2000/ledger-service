package dev.yefymovych.ledger.error;

public class SameAccountException extends BusinessRuleException {

    public SameAccountException() {
        super("SAME_ACCOUNT", "source and destination account must be different");
    }
}

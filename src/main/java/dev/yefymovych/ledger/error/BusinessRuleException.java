package dev.yefymovych.ledger.error;

/** A well-formed request that the ledger rules forbid (HTTP 422). */
public class BusinessRuleException extends RuntimeException {

    private final String code;

    public BusinessRuleException(String code, String message) {
        super(message);
        this.code = code;
    }

    /** Stable machine-readable reason, e.g. INSUFFICIENT_FUNDS. */
    public String getCode() {
        return code;
    }
}

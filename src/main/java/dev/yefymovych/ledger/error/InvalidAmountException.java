package dev.yefymovych.ledger.error;

/** The amount is malformed: not positive, too many decimals or too large (HTTP 400). */
public class InvalidAmountException extends RuntimeException {

    public InvalidAmountException(String message) {
        super(message);
    }
}

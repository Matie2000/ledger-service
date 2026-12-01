package dev.yefymovych.ledger.error;

/** The requested account or transfer does not exist (HTTP 404). */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }
}

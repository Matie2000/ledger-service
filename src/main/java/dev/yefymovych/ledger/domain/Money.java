package dev.yefymovych.ledger.domain;

import java.math.BigDecimal;

import dev.yefymovych.ledger.error.InvalidAmountException;

/**
 * Rules for money amounts. Every amount in the system is a BigDecimal with scale 2
 * (it matches the NUMERIC(19,2) database columns). Rounding is never done silently:
 * 10.505 is rejected instead of being turned into 10.51, because silently changing
 * an amount in a payments system is a bug, not a convenience.
 */
public final class Money {

    public static final int SCALE = 2;
    public static final BigDecimal ZERO = BigDecimal.ZERO.setScale(SCALE);

    /** Largest value that fits into NUMERIC(19,2). */
    private static final BigDecimal MAX = new BigDecimal("99999999999999999.99");

    private Money() {
    }

    /** Validates a positive amount with at most 2 decimals and returns it with scale exactly 2. */
    public static BigDecimal positive(BigDecimal amount) {
        if (amount == null) {
            throw new InvalidAmountException("amount is required");
        }
        if (amount.scale() > SCALE) {
            throw new InvalidAmountException("amount must have at most 2 decimal places");
        }
        if (amount.signum() <= 0) {
            throw new InvalidAmountException("amount must be greater than zero");
        }
        if (amount.compareTo(MAX) > 0) {
            throw new InvalidAmountException("amount is too large");
        }
        return amount.setScale(SCALE);
    }
}

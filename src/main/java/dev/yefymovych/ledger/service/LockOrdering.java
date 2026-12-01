package dev.yefymovych.ledger.service;

import java.util.List;

/**
 * Decides the order in which account rows are locked.
 *
 * <p>If transfer 1 locks A then B while transfer 2 locks B then A, each can end up
 * holding one lock and waiting for the other: a deadlock. If every transfer locks the
 * lower id first, whoever gets the lower row first also gets the higher one, so
 * nobody waits in a cycle.
 */
public final class LockOrdering {

    private LockOrdering() {
    }

    /** Returns the two account ids in the order they must be locked (ascending). */
    public static List<Long> ascending(long firstAccountId, long secondAccountId) {
        if (firstAccountId == secondAccountId) {
            throw new IllegalArgumentException("cannot lock the same account twice: " + firstAccountId);
        }
        return firstAccountId < secondAccountId
                ? List.of(firstAccountId, secondAccountId)
                : List.of(secondAccountId, firstAccountId);
    }
}

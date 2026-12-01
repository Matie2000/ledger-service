package dev.yefymovych.ledger.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

class LockOrderingTest {

    @Test
    void lowerIdComesFirstInEitherArgumentOrder() {
        assertThat(LockOrdering.ascending(1, 2)).containsExactly(1L, 2L);
        assertThat(LockOrdering.ascending(9, 3)).containsExactly(3L, 9L);
    }

    @Test
    void oppositeTransfersLockInTheSameOrder() {
        // A to B and B to A must lock the rows in the same sequence, or they can deadlock.
        List<Long> aToB = LockOrdering.ascending(7, 42);
        List<Long> bToA = LockOrdering.ascending(42, 7);

        assertThat(aToB).isEqualTo(bToA);
    }

    @Test
    void sameAccountTwiceIsRejected() {
        assertThatThrownBy(() -> LockOrdering.ascending(5, 5)).isInstanceOf(IllegalArgumentException.class);
    }
}

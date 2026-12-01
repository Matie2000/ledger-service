package dev.yefymovych.ledger.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;

import org.junit.jupiter.api.Test;

class ClockConfigTest {

    /**
     * Regression test: on Linux the system clock has nanosecond precision, the database keeps
     * microseconds. A timestamp that the database would round must never leave this clock,
     * otherwise a replayed transfer differs from the original response.
     */
    @Test
    void clockNeverReturnsMoreThanMicrosecondPrecision() {
        Clock clock = new ClockConfig().clock();
        for (int i = 0; i < 1_000; i++) {
            Instant now = clock.instant();
            assertThat(now.getNano() % 1_000).isZero();
        }
    }
}

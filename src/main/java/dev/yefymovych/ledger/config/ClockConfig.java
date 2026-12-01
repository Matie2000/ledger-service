package dev.yefymovych.ledger.config;

import java.time.Clock;
import java.time.Duration;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ClockConfig {

    /**
     * Time comes from an injected Clock so tests can replace it with a fixed one.
     *
     * <p>The clock ticks in microseconds on purpose. The database stores timestamps with
     * microsecond precision, while the system clock on Linux has nanoseconds. Without this, a
     * freshly created transfer would be returned with nine fractional digits and the same
     * transfer read back from the database (an idempotent replay) with six, so the two
     * responses would not be identical.
     */
    @Bean
    public Clock clock() {
        return Clock.tick(Clock.systemUTC(), Duration.ofNanos(1_000));
    }
}

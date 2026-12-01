package dev.yefymovych.ledger.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ClockConfig {

    /** Time comes from an injected Clock so tests can replace it with a fixed one. */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}

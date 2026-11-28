package dev.portfolio.resourcebooking.shared.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Business logic reads the time from an injected {@link Clock} instead of {@code Instant.now()}.
 * Time-dependent rules (token expiry, cancellation windows) can then be tested with a fixed clock.
 */
@Configuration(proxyBeanMethods = false)
class TimeConfig {

  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }
}

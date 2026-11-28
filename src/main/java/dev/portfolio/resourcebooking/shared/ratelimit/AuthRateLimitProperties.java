package dev.portfolio.resourcebooking.shared.ratelimit;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Budget for unauthenticated auth endpoints, per client IP: at most {@code capacity} requests per
 * {@code refillPeriod}, refilled gradually.
 */
@ConfigurationProperties("app.rate-limit.auth")
public record AuthRateLimitProperties(int capacity, Duration refillPeriod) {

  public AuthRateLimitProperties {
    if (capacity <= 0) {
      throw new IllegalArgumentException("app.rate-limit.auth.capacity must be positive");
    }
    if (refillPeriod == null || refillPeriod.isNegative() || refillPeriod.isZero()) {
      throw new IllegalArgumentException("app.rate-limit.auth.refill-period must be positive");
    }
  }
}

package dev.portfolio.resourcebooking.shared.ratelimit;

import java.time.Duration;

/** Thrown when a client exceeds its request budget; mapped to {@code 429} with Retry-After. */
public class RateLimitExceededException extends RuntimeException {

  private final Duration retryAfter;

  public RateLimitExceededException(Duration retryAfter) {
    super("Too many requests. Retry later.");
    this.retryAfter = retryAfter;
  }

  /** Whole seconds to wait, rounded up and never zero, as required by the Retry-After header. */
  public long retryAfterSeconds() {
    long seconds = (retryAfter.toMillis() + 999) / 1000;
    return Math.max(1, seconds);
  }
}

package dev.portfolio.resourcebooking.shared.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class RateLimitExceededExceptionTest {

  @Test
  void retryAfterIsRoundedUpToWholeSeconds() {
    assertThat(new RateLimitExceededException(Duration.ofMillis(1001)).retryAfterSeconds())
        .isEqualTo(2);
    assertThat(new RateLimitExceededException(Duration.ofSeconds(6)).retryAfterSeconds())
        .isEqualTo(6);
  }

  @Test
  void retryAfterIsNeverZero() {
    assertThat(new RateLimitExceededException(Duration.ZERO).retryAfterSeconds()).isEqualTo(1);
  }
}

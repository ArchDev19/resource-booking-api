package dev.portfolio.resourcebooking.organization.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class BookingPolicyTest {

  @Test
  void defaultPolicyIsValidAndExposesDurations() {
    BookingPolicy policy = BookingPolicy.DEFAULT;

    assertThat(policy.maxBookingDuration()).isEqualTo(Duration.ofHours(8));
    assertThat(policy.minNotice()).isEqualTo(Duration.ZERO);
    assertThat(policy.maxAdvance()).isEqualTo(Duration.ofDays(90));
    assertThat(policy.cancellationNotice()).isEqualTo(Duration.ofHours(1));
  }

  @Test
  void acceptsInclusiveBounds() {
    assertThat(new BookingPolicy(15, 0, 1, 0)).isNotNull();
    assertThat(new BookingPolicy(10080, 10080, 730, 10080)).isNotNull();
  }

  @ParameterizedTest(name = "[{0}, {1}, {2}, {3}] rejected because of {4}")
  @CsvSource({
    "14,    0,     1,   0,     maxBookingMinutes",
    "10081, 0,     1,   0,     maxBookingMinutes",
    "60,    -1,    1,   0,     minNoticeMinutes",
    "60,    10081, 1,   0,     minNoticeMinutes",
    "60,    0,     0,   0,     maxAdvanceDays",
    "60,    0,     731, 0,     maxAdvanceDays",
    "60,    0,     1,   -1,    cancellationNoticeMinutes",
    "60,    0,     1,   10081, cancellationNoticeMinutes"
  })
  void rejectsOutOfRangeValues(int max, int notice, int advance, int cancel, String field) {
    assertThatThrownBy(() -> new BookingPolicy(max, notice, advance, cancel))
        .isInstanceOf(InvalidBookingPolicyException.class)
        .hasMessageStartingWith(field);
  }
}

package dev.portfolio.resourcebooking.booking.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TimeSlotTest {

  private static TimeSlot slot(String start, String end) {
    return new TimeSlot(Instant.parse(start), Instant.parse(end));
  }

  @Test
  void durationIsComputed() {
    assertThat(slot("2026-12-01T09:00:00Z", "2026-12-01T10:30:00Z").duration())
        .isEqualTo(Duration.ofMinutes(90));
  }

  @ParameterizedTest(name = "[{0}, {1}) vs [{2}, {3}) overlap: {4}")
  @CsvSource({
    "09:00, 10:00, 10:00, 11:00, false",
    "09:00, 10:00, 08:00, 09:00, false",
    "09:00, 10:00, 09:30, 10:30, true",
    "09:00, 10:00, 08:00, 12:00, true",
    "09:00, 10:00, 09:00, 10:00, true",
    "09:00, 10:00, 09:15, 09:45, true"
  })
  void halfOpenOverlap(String s1, String e1, String s2, String e2, boolean expected) {
    TimeSlot a = slot("2026-12-01T" + s1 + ":00Z", "2026-12-01T" + e1 + ":00Z");
    TimeSlot b = slot("2026-12-01T" + s2 + ":00Z", "2026-12-01T" + e2 + ":00Z");

    assertThat(a.overlaps(b)).isEqualTo(expected);
    assertThat(b.overlaps(a)).isEqualTo(expected);
  }

  @Test
  void endMustBeAfterStart() {
    assertThatThrownBy(() -> slot("2026-12-01T10:00:00Z", "2026-12-01T10:00:00Z"))
        .isInstanceOf(BookingRuleViolationException.class)
        .hasMessageContaining("end must be after start");
  }

  @Test
  void boundsMustBeWholeMinutes() {
    assertThatThrownBy(() -> slot("2026-12-01T10:00:30Z", "2026-12-01T11:00:00Z"))
        .isInstanceOf(BookingRuleViolationException.class)
        .hasMessageContaining("whole minutes");
  }

  @Test
  void startedAndEndedAreInclusiveAtTheBoundary() {
    TimeSlot slot = slot("2026-12-01T09:00:00Z", "2026-12-01T10:00:00Z");

    assertThat(slot.hasStartedAt(Instant.parse("2026-12-01T08:59:59Z"))).isFalse();
    assertThat(slot.hasStartedAt(Instant.parse("2026-12-01T09:00:00Z"))).isTrue();
    assertThat(slot.hasEndedAt(Instant.parse("2026-12-01T10:00:00Z"))).isTrue();
  }
}

package dev.portfolio.resourcebooking.booking.domain;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * A half-open interval {@code [start, end)}: a slot ending at 11:00 and one starting at 11:00 do
 * not overlap. This matches the {@code '[)'} range in the database exclusion constraint.
 *
 * <p>Both ends must be whole minutes. That keeps slots readable and rules out sub-second "gaps"
 * that would let two bookings appear back-to-back while overlapping in practice.
 */
public record TimeSlot(Instant start, Instant end) {

  public TimeSlot {
    Objects.requireNonNull(start, "start");
    Objects.requireNonNull(end, "end");
    if (!end.isAfter(start)) {
      throw new BookingRuleViolationException("invalid-time-slot", "end must be after start");
    }
    if (!isWholeMinute(start) || !isWholeMinute(end)) {
      throw new BookingRuleViolationException(
          "invalid-time-slot", "start and end must be whole minutes (seconds = 0)");
    }
  }

  public Duration duration() {
    return Duration.between(start, end);
  }

  public boolean overlaps(TimeSlot other) {
    return start.isBefore(other.end) && other.start.isBefore(end);
  }

  public boolean hasStartedAt(Instant instant) {
    return !instant.isBefore(start);
  }

  public boolean hasEndedAt(Instant instant) {
    return !instant.isBefore(end);
  }

  private static boolean isWholeMinute(Instant instant) {
    return instant.truncatedTo(ChronoUnit.MINUTES).equals(instant);
  }
}

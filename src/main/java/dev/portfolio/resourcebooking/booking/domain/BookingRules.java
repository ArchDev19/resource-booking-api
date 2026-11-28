package dev.portfolio.resourcebooking.booking.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * The organization's booking policy as the booking domain sees it. Built by the application layer
 * from the organization module's policy, so this domain does not depend on that module.
 */
public record BookingRules(
    Duration maxDuration, Duration minNotice, Duration maxAdvance, Duration cancellationNotice) {

  public BookingRules {
    Objects.requireNonNull(maxDuration, "maxDuration");
    Objects.requireNonNull(minNotice, "minNotice");
    Objects.requireNonNull(maxAdvance, "maxAdvance");
    Objects.requireNonNull(cancellationNotice, "cancellationNotice");
  }

  /** Rules checked when a booking is requested, in order of how a user would fix them. */
  void checkNewBooking(TimeSlot slot, Instant now) {
    if (slot.hasStartedAt(now)) {
      throw new BookingRuleViolationException(
          "booking-in-the-past", "A booking must start in the future");
    }
    if (slot.duration().compareTo(maxDuration) > 0) {
      throw new BookingRuleViolationException(
          "booking-too-long",
          "A booking may last at most %d minutes".formatted(maxDuration.toMinutes()));
    }
    if (slot.start().isBefore(now.plus(minNotice))) {
      throw new BookingRuleViolationException(
          "insufficient-notice",
          "A booking must be made at least %d minutes in advance".formatted(minNotice.toMinutes()));
    }
    if (slot.start().isAfter(now.plus(maxAdvance))) {
      throw new BookingRuleViolationException(
          "too-far-in-advance",
          "A booking may start at most %d days from now".formatted(maxAdvance.toDays()));
    }
  }
}

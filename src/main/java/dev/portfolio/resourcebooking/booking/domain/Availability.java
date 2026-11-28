package dev.portfolio.resourcebooking.booking.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Free and busy time of one resource inside a window. Pure function of its inputs, so it is
 * unit-tested exhaustively without a database.
 *
 * @param busy slots held by active bookings, clipped to the window and sorted
 * @param free gaps between them that are at least {@code minDuration} long
 */
public record Availability(TimeSlot window, List<BusySlot> busy, List<TimeSlot> free) {

  /** Longest window one query may cover; bounds the work per request. */
  public static final Duration MAX_WINDOW = Duration.ofDays(31);

  /** A held slot. Who holds it is deliberately not part of it: members see when, not who. */
  public record BusySlot(TimeSlot slot, BookingStatus status) {}

  public Availability {
    busy = List.copyOf(busy);
    free = List.copyOf(free);
  }

  /**
   * Sweep line over the busy slots in start order. Overlapping busy slots cannot exist for one
   * resource, but the algorithm does not rely on it (it keeps the furthest end seen).
   */
  public static Availability of(TimeSlot window, List<Booking> holding, Duration minDuration) {
    Objects.requireNonNull(window, "window");
    Objects.requireNonNull(minDuration, "minDuration");
    if (window.duration().compareTo(MAX_WINDOW) > 0) {
      throw new BookingRuleViolationException(
          "availability-window-too-large",
          "The availability window may span at most %d days".formatted(MAX_WINDOW.toDays()));
    }
    List<BusySlot> busy =
        holding.stream()
            .filter(b -> b.status().holdsSlot() && b.slot().overlaps(window))
            .sorted(Comparator.comparing((Booking b) -> b.slot().start()))
            .map(b -> new BusySlot(clip(b.slot(), window), b.status()))
            .toList();

    List<TimeSlot> free = new ArrayList<>();
    Instant cursor = window.start();
    for (BusySlot held : busy) {
      addGap(free, cursor, held.slot().start(), minDuration);
      if (held.slot().end().isAfter(cursor)) {
        cursor = held.slot().end();
      }
    }
    addGap(free, cursor, window.end(), minDuration);
    return new Availability(window, busy, free);
  }

  private static void addGap(List<TimeSlot> free, Instant from, Instant to, Duration min) {
    if (to.isAfter(from) && Duration.between(from, to).compareTo(min) >= 0) {
      free.add(new TimeSlot(from, to));
    }
  }

  private static TimeSlot clip(TimeSlot slot, TimeSlot window) {
    Instant start = slot.start().isBefore(window.start()) ? window.start() : slot.start();
    Instant end = slot.end().isAfter(window.end()) ? window.end() : slot.end();
    return new TimeSlot(start, end);
  }
}

package dev.portfolio.resourcebooking.booking.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AvailabilityTest {

  private static final Instant NOW = Instant.parse("2026-12-01T00:00:00Z");
  private static final BookingRules RULES =
      new BookingRules(Duration.ofHours(24), Duration.ZERO, Duration.ofDays(30), Duration.ZERO);
  private static final TimeSlot WINDOW = slot("09:00", "17:00");

  private static TimeSlot slot(String start, String end) {
    return new TimeSlot(
        Instant.parse("2026-12-01T" + start + ":00Z"), Instant.parse("2026-12-01T" + end + ":00Z"));
  }

  private static Booking booking(String start, String end, boolean pending) {
    return Booking.request(
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        slot(start, end),
        null,
        RULES,
        pending,
        NOW);
  }

  @Test
  void emptyResourceIsFreeForTheWholeWindow() {
    Availability availability = Availability.of(WINDOW, List.of(), Duration.ofMinutes(1));

    assertThat(availability.busy()).isEmpty();
    assertThat(availability.free()).containsExactly(WINDOW);
  }

  @Test
  void gapsBetweenBookingsAreFreeAndInputOrderDoesNotMatter() {
    var afternoon = booking("14:00", "15:00", true);
    var morning = booking("10:00", "11:00", false);

    Availability availability =
        Availability.of(WINDOW, List.of(afternoon, morning), Duration.ofMinutes(1));

    assertThat(availability.busy())
        .extracting(Availability.BusySlot::status)
        .containsExactly(BookingStatus.CONFIRMED, BookingStatus.PENDING);
    assertThat(availability.free())
        .containsExactly(slot("09:00", "10:00"), slot("11:00", "14:00"), slot("15:00", "17:00"));
  }

  @Test
  void backToBackBookingsLeaveNoZeroLengthGap() {
    Availability availability =
        Availability.of(
            WINDOW,
            List.of(booking("10:00", "11:00", false), booking("11:00", "12:00", false)),
            Duration.ofMinutes(1));

    assertThat(availability.free()).containsExactly(slot("09:00", "10:00"), slot("12:00", "17:00"));
  }

  @Test
  void bookingsCrossingTheWindowEdgesAreClipped() {
    Availability availability =
        Availability.of(
            WINDOW,
            List.of(booking("08:00", "10:00", false), booking("16:00", "18:00", false)),
            Duration.ofMinutes(1));

    assertThat(availability.busy())
        .extracting(Availability.BusySlot::slot)
        .containsExactly(slot("09:00", "10:00"), slot("16:00", "17:00"));
    assertThat(availability.free()).containsExactly(slot("10:00", "16:00"));
  }

  @Test
  void minDurationFiltersShortGaps() {
    Availability availability =
        Availability.of(WINDOW, List.of(booking("09:30", "16:00", false)), Duration.ofHours(1));

    assertThat(availability.free()).containsExactly(slot("16:00", "17:00"));
  }

  @Test
  void inactiveAndOutsideBookingsAreIgnored() {
    Booking cancelled = booking("10:00", "11:00", false);
    cancelled.cancel(UUID.randomUUID(), true, RULES, NOW);

    Availability availability =
        Availability.of(
            WINDOW, List.of(cancelled, booking("18:00", "19:00", false)), Duration.ofMinutes(1));

    assertThat(availability.busy()).isEmpty();
    assertThat(availability.free()).containsExactly(WINDOW);
  }

  @Test
  void windowIsBounded() {
    TimeSlot tooLong = new TimeSlot(NOW, NOW.plus(Duration.ofDays(32)));

    assertThatThrownBy(() -> Availability.of(tooLong, List.of(), Duration.ofMinutes(1)))
        .extracting("code")
        .isEqualTo("availability-window-too-large");
  }
}

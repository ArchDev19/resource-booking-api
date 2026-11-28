package dev.portfolio.resourcebooking.booking.application;

import dev.portfolio.resourcebooking.booking.domain.BookingStatus;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Search criteria; {@code null} fields mean "any". {@code from}/{@code to} select bookings that
 * <em>overlap</em> the window, so a booking from 9:00 to 11:00 is found when searching 10:00–12:00.
 */
public record BookingQuery(
    UUID organizationId,
    UUID bookedBy,
    UUID resourceId,
    BookingStatus status,
    Instant from,
    Instant to) {

  public BookingQuery {
    Objects.requireNonNull(organizationId, "organizationId");
  }

  BookingQuery restrictedTo(UUID userId) {
    return new BookingQuery(organizationId, userId, resourceId, status, from, to);
  }
}

package dev.portfolio.resourcebooking.booking.api;

import dev.portfolio.resourcebooking.booking.domain.Booking;
import dev.portfolio.resourcebooking.booking.domain.BookingStatus;
import dev.portfolio.resourcebooking.booking.domain.TimeSlot;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;

final class BookingDtos {

  private BookingDtos() {}

  /** Times are ISO-8601 with an offset; they are stored and returned in UTC. */
  record CreateBookingRequest(
      @NotNull UUID resourceId,
      @NotNull @Schema(example = "2026-12-01T09:00:00+01:00") OffsetDateTime start,
      @NotNull @Schema(example = "2026-12-01T10:30:00+01:00") OffsetDateTime end,
      @Size(max = 200) @Schema(example = "Sprint planning") String purpose) {

    TimeSlot slot() {
      return new TimeSlot(start.toInstant(), end.toInstant());
    }
  }

  record RejectBookingRequest(
      @Size(max = 500) @Schema(example = "The room is reserved for the board meeting")
          String note) {}

  record BookingResponse(
      UUID id,
      UUID resourceId,
      UUID bookedBy,
      Instant start,
      Instant end,
      BookingStatus status,
      String purpose,
      UUID decidedBy,
      Instant decidedAt,
      String decisionNote,
      UUID cancelledBy,
      Instant cancelledAt,
      Instant createdAt) {

    static BookingResponse from(Booking booking) {
      Booking.Snapshot s = booking.snapshot();
      return new BookingResponse(
          s.id(),
          s.resourceId(),
          s.bookedBy(),
          s.slot().start(),
          s.slot().end(),
          s.status(),
          s.purpose(),
          s.decidedBy(),
          s.decidedAt(),
          s.decisionNote(),
          s.cancelledBy(),
          s.cancelledAt(),
          s.createdAt());
    }
  }
}

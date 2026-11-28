package dev.portfolio.resourcebooking.booking.api;

import dev.portfolio.resourcebooking.booking.application.BookingService;
import dev.portfolio.resourcebooking.booking.domain.Availability;
import dev.portfolio.resourcebooking.booking.domain.BookingStatus;
import dev.portfolio.resourcebooking.booking.domain.TimeSlot;
import dev.portfolio.resourcebooking.shared.openapi.OpenApiConfig;
import dev.portfolio.resourcebooking.shared.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Lives in the booking module because availability is derived from bookings. */
@RestController
@Tag(name = "Bookings")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
class AvailabilityController {

  private final BookingService bookingService;

  AvailabilityController(BookingService bookingService) {
    this.bookingService = bookingService;
  }

  @GetMapping("/api/v1/organizations/{organizationId}/resources/{resourceId}/availability")
  @Operation(
      summary = "Busy and free time of a resource (any member)",
      description =
          "Window of at most 31 days, bounds in whole minutes. Busy slots do not reveal who"
              + " booked them. minDuration (minutes) keeps only free gaps at least that long.")
  AvailabilityResponse availability(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID organizationId,
      @PathVariable UUID resourceId,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
      @Parameter(description = "Only free gaps at least this many minutes long")
          @RequestParam(defaultValue = "1")
          @Min(1)
          @Max(44640)
          int minDuration) {
    Availability availability =
        bookingService.availability(
            organizationId,
            AuthenticatedUser.idOf(jwt),
            resourceId,
            new TimeSlot(from.toInstant(), to.toInstant()),
            Duration.ofMinutes(minDuration));
    return AvailabilityResponse.from(availability);
  }

  record Interval(Instant start, Instant end) {
    static Interval from(TimeSlot slot) {
      return new Interval(slot.start(), slot.end());
    }
  }

  record BusyInterval(Instant start, Instant end, BookingStatus status) {}

  record AvailabilityResponse(
      Instant from, Instant to, List<BusyInterval> busy, List<Interval> free) {

    static AvailabilityResponse from(Availability a) {
      return new AvailabilityResponse(
          a.window().start(),
          a.window().end(),
          a.busy().stream()
              .map(b -> new BusyInterval(b.slot().start(), b.slot().end(), b.status()))
              .toList(),
          a.free().stream().map(Interval::from).toList());
    }
  }
}

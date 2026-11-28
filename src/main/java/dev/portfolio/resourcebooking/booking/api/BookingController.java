package dev.portfolio.resourcebooking.booking.api;

import dev.portfolio.resourcebooking.booking.api.BookingDtos.BookingResponse;
import dev.portfolio.resourcebooking.booking.api.BookingDtos.CreateBookingRequest;
import dev.portfolio.resourcebooking.booking.api.BookingDtos.RejectBookingRequest;
import dev.portfolio.resourcebooking.booking.application.BookingQuery;
import dev.portfolio.resourcebooking.booking.application.BookingService;
import dev.portfolio.resourcebooking.booking.domain.Booking;
import dev.portfolio.resourcebooking.booking.domain.BookingStatus;
import dev.portfolio.resourcebooking.shared.openapi.OpenApiConfig;
import dev.portfolio.resourcebooking.shared.security.AuthenticatedUser;
import dev.portfolio.resourcebooking.shared.web.PageResponse;
import dev.portfolio.resourcebooking.shared.web.Paging;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.net.URI;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lifecycle transitions are explicit action endpoints ({@code POST .../approve}) rather than a
 * {@code PATCH} of the status field. Each action has its own permission and rules, so it is
 * documented, authorized and audited on its own, and clients cannot try arbitrary transitions.
 */
@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/bookings")
@Tag(name = "Bookings", description = "Book resources; approve, reject and cancel bookings")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
class BookingController {

  /** Chronological; the id breaks ties for deterministic paging. */
  private static final Sort CHRONOLOGICAL = Sort.by("startsAt", "id");

  private final BookingService bookingService;

  BookingController(BookingService bookingService) {
    this.bookingService = bookingService;
  }

  @PostMapping
  @Operation(
      summary = "Book a resource",
      description =
          "CONFIRMED immediately, or PENDING when the resource requires approval and the caller"
              + " is not a MANAGER.")
  @ApiResponse(responseCode = "201", description = "Booked")
  @ApiResponse(responseCode = "409", description = "Overlaps another active booking")
  @ApiResponse(responseCode = "422", description = "Breaks the booking policy")
  ResponseEntity<BookingResponse> create(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID organizationId,
      @Valid @RequestBody CreateBookingRequest request) {
    Booking booking =
        bookingService.create(
            organizationId,
            AuthenticatedUser.idOf(jwt),
            request.resourceId(),
            request.slot(),
            request.purpose());
    URI location =
        URI.create("/api/v1/organizations/%s/bookings/%s".formatted(organizationId, booking.id()));
    return ResponseEntity.created(location).body(BookingResponse.from(booking));
  }

  @GetMapping
  @Operation(
      summary = "Search bookings",
      description =
          "MEMBERs only ever see their own bookings; MANAGERs see all and may filter by bookedBy."
              + " from/to select bookings overlapping that window.")
  PageResponse<BookingResponse> search(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID organizationId,
      @RequestParam(required = false) UUID resourceId,
      @RequestParam(required = false) UUID bookedBy,
      @RequestParam(required = false) BookingStatus status,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          OffsetDateTime from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          OffsetDateTime to,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "" + Paging.DEFAULT_SIZE) @Min(1) @Max(Paging.MAX_SIZE)
          int size) {
    Instant fromInstant = from == null ? null : from.toInstant();
    Instant toInstant = to == null ? null : to.toInstant();
    if (fromInstant != null && toInstant != null && !fromInstant.isBefore(toInstant)) {
      throw new InvalidTimeRangeException();
    }
    var query =
        new BookingQuery(organizationId, bookedBy, resourceId, status, fromInstant, toInstant);
    var result =
        bookingService.search(
            AuthenticatedUser.idOf(jwt), query, PageRequest.of(page, size, CHRONOLOGICAL));
    return PageResponse.from(result, BookingResponse::from);
  }

  @GetMapping("/{bookingId}")
  @Operation(summary = "Get a booking (own, or any as MANAGER)")
  BookingResponse get(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID organizationId,
      @PathVariable UUID bookingId) {
    return BookingResponse.from(
        bookingService.get(organizationId, AuthenticatedUser.idOf(jwt), bookingId));
  }

  @PostMapping("/{bookingId}/approve")
  @Operation(summary = "Approve a pending booking (MANAGER)")
  BookingResponse approve(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID organizationId,
      @PathVariable UUID bookingId) {
    return BookingResponse.from(
        bookingService.approve(organizationId, AuthenticatedUser.idOf(jwt), bookingId));
  }

  @PostMapping("/{bookingId}/reject")
  @Operation(summary = "Reject a pending booking (MANAGER); frees the slot")
  BookingResponse reject(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID organizationId,
      @PathVariable UUID bookingId,
      @Valid @RequestBody(required = false) RejectBookingRequest request) {
    String note = request == null ? null : request.note();
    return BookingResponse.from(
        bookingService.reject(organizationId, AuthenticatedUser.idOf(jwt), bookingId, note));
  }

  @PostMapping("/{bookingId}/cancel")
  @Operation(
      summary = "Cancel a booking; frees the slot",
      description =
          "Owners must respect the organization's cancellation notice for confirmed bookings;"
              + " MANAGERs may cancel any booking until it ends.")
  BookingResponse cancel(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID organizationId,
      @PathVariable UUID bookingId) {
    return BookingResponse.from(
        bookingService.cancel(organizationId, AuthenticatedUser.idOf(jwt), bookingId));
  }
}

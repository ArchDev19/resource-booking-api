package dev.portfolio.resourcebooking.organization.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.Duration;

/**
 * Rules every booking in an organization must respect. It is an immutable value object: changing
 * the policy means replacing it as a whole.
 *
 * <p>The bounds are public constants so the API layer can reuse them in its Bean Validation
 * annotations (and therefore in the OpenAPI contract). The compact constructor checks them again,
 * so an invalid policy cannot exist no matter how it was created. The database has the same {@code
 * CHECK} constraints as a last line of defense.
 *
 * @param maxBookingMinutes longest allowed booking
 * @param minNoticeMinutes how far in advance a booking must be made
 * @param maxAdvanceDays how far into the future a booking may start
 * @param cancellationNoticeMinutes latest a member may cancel before the start
 */
@Embeddable
public record BookingPolicy(
    @Column(name = "max_booking_minutes", nullable = false) int maxBookingMinutes,
    @Column(name = "min_notice_minutes", nullable = false) int minNoticeMinutes,
    @Column(name = "max_advance_days", nullable = false) int maxAdvanceDays,
    @Column(name = "cancellation_notice_minutes", nullable = false) int cancellationNoticeMinutes) {

  public static final int MIN_BOOKING_MINUTES = 15;
  public static final int ONE_WEEK_MINUTES = 7 * 24 * 60;
  public static final int MAX_ADVANCE_DAYS_LIMIT = 730;

  /** Sensible defaults for a new organization: up to 8 h, up to 90 days ahead, 1 h to cancel. */
  public static final BookingPolicy DEFAULT = new BookingPolicy(8 * 60, 0, 90, 60);

  public BookingPolicy {
    requireBetween("maxBookingMinutes", maxBookingMinutes, MIN_BOOKING_MINUTES, ONE_WEEK_MINUTES);
    requireBetween("minNoticeMinutes", minNoticeMinutes, 0, ONE_WEEK_MINUTES);
    requireBetween("maxAdvanceDays", maxAdvanceDays, 1, MAX_ADVANCE_DAYS_LIMIT);
    requireBetween("cancellationNoticeMinutes", cancellationNoticeMinutes, 0, ONE_WEEK_MINUTES);
  }

  public Duration maxBookingDuration() {
    return Duration.ofMinutes(maxBookingMinutes);
  }

  public Duration minNotice() {
    return Duration.ofMinutes(minNoticeMinutes);
  }

  public Duration maxAdvance() {
    return Duration.ofDays(maxAdvanceDays);
  }

  public Duration cancellationNotice() {
    return Duration.ofMinutes(cancellationNoticeMinutes);
  }

  private static void requireBetween(String field, int value, int min, int max) {
    if (value < min || value > max) {
      throw new InvalidBookingPolicyException(
          "%s must be between %d and %d".formatted(field, min, max));
    }
  }
}

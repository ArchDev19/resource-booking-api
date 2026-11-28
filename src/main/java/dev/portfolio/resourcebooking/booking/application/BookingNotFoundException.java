package dev.portfolio.resourcebooking.booking.application;

import dev.portfolio.resourcebooking.shared.error.ApplicationException;
import dev.portfolio.resourcebooking.shared.error.ErrorCategory;

/**
 * No such booking in the organization, <em>or</em> it belongs to another member and the caller is
 * not a manager. Both look the same, so members cannot probe other people's bookings.
 */
public class BookingNotFoundException extends ApplicationException {

  public BookingNotFoundException() {
    super(ErrorCategory.NOT_FOUND, "booking-not-found", "Booking not found");
  }
}

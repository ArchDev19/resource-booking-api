package dev.portfolio.resourcebooking.booking.domain;

import dev.portfolio.resourcebooking.shared.error.ApplicationException;
import dev.portfolio.resourcebooking.shared.error.ErrorCategory;

/** Another active booking already holds an overlapping time on the same resource. */
public class SlotUnavailableException extends ApplicationException {

  public SlotUnavailableException() {
    super(
        ErrorCategory.CONFLICT,
        "slot-unavailable",
        "The resource is already booked for an overlapping time");
  }
}

package dev.portfolio.resourcebooking.booking.api;

import dev.portfolio.resourcebooking.shared.error.ApplicationException;
import dev.portfolio.resourcebooking.shared.error.ErrorCategory;

class InvalidTimeRangeException extends ApplicationException {

  InvalidTimeRangeException() {
    super(ErrorCategory.VALIDATION, "invalid-time-range", "'from' must be before 'to'");
  }
}

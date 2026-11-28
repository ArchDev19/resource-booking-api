package dev.portfolio.resourcebooking.organization.domain;

import dev.portfolio.resourcebooking.shared.error.ApplicationException;
import dev.portfolio.resourcebooking.shared.error.ErrorCategory;

/** A booking policy value is outside its allowed range. */
public class InvalidBookingPolicyException extends ApplicationException {

  InvalidBookingPolicyException(String message) {
    super(ErrorCategory.VALIDATION, "invalid-booking-policy", message);
  }
}

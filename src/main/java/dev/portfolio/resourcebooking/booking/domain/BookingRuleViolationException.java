package dev.portfolio.resourcebooking.booking.domain;

import dev.portfolio.resourcebooking.shared.error.ApplicationException;
import dev.portfolio.resourcebooking.shared.error.ErrorCategory;

/**
 * A request breaks a booking rule (policy, time window or lifecycle). Each rule has its own stable
 * {@code code}, so clients can explain exactly what went wrong.
 */
public class BookingRuleViolationException extends ApplicationException {

  BookingRuleViolationException(String code, String message) {
    super(ErrorCategory.BUSINESS_RULE, code, message);
  }
}

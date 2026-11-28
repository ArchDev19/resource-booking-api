package dev.portfolio.resourcebooking.resource.domain;

import dev.portfolio.resourcebooking.shared.error.ApplicationException;
import dev.portfolio.resourcebooking.shared.error.ErrorCategory;

/** Resource attributes that break an invariant (the API normally rejects them earlier). */
public class InvalidResourceException extends ApplicationException {

  InvalidResourceException(String message) {
    super(ErrorCategory.VALIDATION, "invalid-resource", message);
  }
}

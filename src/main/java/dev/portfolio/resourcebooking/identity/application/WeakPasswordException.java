package dev.portfolio.resourcebooking.identity.application;

import dev.portfolio.resourcebooking.shared.error.ApplicationException;
import dev.portfolio.resourcebooking.shared.error.ErrorCategory;

/** Password does not meet {@link PasswordPolicy}. */
public class WeakPasswordException extends ApplicationException {

  public WeakPasswordException(String reason) {
    super(ErrorCategory.VALIDATION, "weak-password", reason);
  }
}

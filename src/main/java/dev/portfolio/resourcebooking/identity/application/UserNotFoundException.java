package dev.portfolio.resourcebooking.identity.application;

import dev.portfolio.resourcebooking.shared.error.ApplicationException;
import dev.portfolio.resourcebooking.shared.error.ErrorCategory;

/** Authenticated subject no longer has an account. */
public class UserNotFoundException extends ApplicationException {

  public UserNotFoundException() {
    super(ErrorCategory.NOT_FOUND, "user-not-found", "User not found");
  }
}

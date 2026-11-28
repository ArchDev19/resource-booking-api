package dev.portfolio.resourcebooking.identity.application;

import dev.portfolio.resourcebooking.shared.error.ApplicationException;
import dev.portfolio.resourcebooking.shared.error.ErrorCategory;

/** Registration with an email that already belongs to an account. */
public class EmailAlreadyRegisteredException extends ApplicationException {

  public EmailAlreadyRegisteredException() {
    super(
        ErrorCategory.CONFLICT,
        "email-already-registered",
        "An account with this email already exists");
  }
}

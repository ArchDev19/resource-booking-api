package dev.portfolio.resourcebooking.organization.application;

import dev.portfolio.resourcebooking.shared.error.ApplicationException;
import dev.portfolio.resourcebooking.shared.error.ErrorCategory;

/** No account matches the email given when adding a member. */
public class UnknownUserException extends ApplicationException {

  public UnknownUserException() {
    super(ErrorCategory.NOT_FOUND, "user-not-found", "No account exists for this email");
  }
}

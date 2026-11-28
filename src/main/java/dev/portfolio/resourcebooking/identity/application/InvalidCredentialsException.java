package dev.portfolio.resourcebooking.identity.application;

import dev.portfolio.resourcebooking.shared.error.ApplicationException;
import dev.portfolio.resourcebooking.shared.error.ErrorCategory;

/**
 * Login failed. The message is deliberately identical for "unknown email" and "wrong password", so
 * responses cannot be used to discover which emails are registered.
 */
public class InvalidCredentialsException extends ApplicationException {

  public InvalidCredentialsException() {
    super(ErrorCategory.UNAUTHENTICATED, "invalid-credentials", "Invalid email or password");
  }
}

package dev.portfolio.resourcebooking.identity.application;

import dev.portfolio.resourcebooking.shared.error.ApplicationException;
import dev.portfolio.resourcebooking.shared.error.ErrorCategory;

/** Refresh token unknown, expired, revoked or reused. One message for all, by design. */
public class InvalidRefreshTokenException extends ApplicationException {

  public InvalidRefreshTokenException() {
    super(
        ErrorCategory.UNAUTHENTICATED,
        "invalid-refresh-token",
        "Refresh token is invalid, expired or revoked");
  }
}

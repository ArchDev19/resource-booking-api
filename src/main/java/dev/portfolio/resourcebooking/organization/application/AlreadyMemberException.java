package dev.portfolio.resourcebooking.organization.application;

import dev.portfolio.resourcebooking.shared.error.ApplicationException;
import dev.portfolio.resourcebooking.shared.error.ErrorCategory;

/** The user already has a membership in the organization. */
public class AlreadyMemberException extends ApplicationException {

  public AlreadyMemberException() {
    super(
        ErrorCategory.CONFLICT,
        "already-member",
        "The user is already a member of this organization");
  }
}

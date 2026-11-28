package dev.portfolio.resourcebooking.organization.application;

import dev.portfolio.resourcebooking.organization.domain.MemberRole;
import dev.portfolio.resourcebooking.shared.error.ApplicationException;
import dev.portfolio.resourcebooking.shared.error.ErrorCategory;

/** The caller is a member of the organization, but their role is too low for the operation. */
public class InsufficientRoleException extends ApplicationException {

  public InsufficientRoleException(MemberRole required) {
    super(
        ErrorCategory.FORBIDDEN,
        "insufficient-role",
        "This operation requires the %s role in the organization".formatted(required));
  }
}

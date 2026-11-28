package dev.portfolio.resourcebooking.organization.application;

import dev.portfolio.resourcebooking.shared.error.ApplicationException;
import dev.portfolio.resourcebooking.shared.error.ErrorCategory;

/** The target user is not a member of the organization. */
public class MemberNotFoundException extends ApplicationException {

  public MemberNotFoundException() {
    super(ErrorCategory.NOT_FOUND, "member-not-found", "Member not found");
  }
}

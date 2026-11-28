package dev.portfolio.resourcebooking.organization.application;

import dev.portfolio.resourcebooking.shared.error.ApplicationException;
import dev.portfolio.resourcebooking.shared.error.ErrorCategory;

/**
 * The organization does not exist <b>or the caller is not a member of it</b>. Both cases look the
 * same, so outsiders cannot probe which organization ids exist.
 */
public class OrganizationNotFoundException extends ApplicationException {

  public OrganizationNotFoundException() {
    super(ErrorCategory.NOT_FOUND, "organization-not-found", "Organization not found");
  }
}

package dev.portfolio.resourcebooking.organization.application;

import dev.portfolio.resourcebooking.shared.error.ApplicationException;
import dev.portfolio.resourcebooking.shared.error.ErrorCategory;

/** The change would leave the organization without any admin. */
public class LastAdminException extends ApplicationException {

  public LastAdminException() {
    super(
        ErrorCategory.BUSINESS_RULE, "last-admin", "An organization must keep at least one admin");
  }
}

package dev.portfolio.resourcebooking.organization.application;

import dev.portfolio.resourcebooking.shared.error.ApplicationException;
import dev.portfolio.resourcebooking.shared.error.ErrorCategory;

/** Another organization already uses the requested slug. */
public class SlugAlreadyTakenException extends ApplicationException {

  public SlugAlreadyTakenException() {
    super(
        ErrorCategory.CONFLICT,
        "slug-already-taken",
        "An organization with this slug already exists");
  }
}

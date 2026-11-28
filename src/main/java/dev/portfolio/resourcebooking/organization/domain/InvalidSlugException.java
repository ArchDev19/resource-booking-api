package dev.portfolio.resourcebooking.organization.domain;

import dev.portfolio.resourcebooking.shared.error.ApplicationException;
import dev.portfolio.resourcebooking.shared.error.ErrorCategory;

public class InvalidSlugException extends ApplicationException {

  InvalidSlugException() {
    super(
        ErrorCategory.VALIDATION,
        "invalid-slug",
        "Slug must be 3-50 characters: letters, digits and inner hyphens");
  }
}

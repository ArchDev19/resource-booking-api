package dev.portfolio.resourcebooking.resource.application;

import dev.portfolio.resourcebooking.shared.error.ApplicationException;
import dev.portfolio.resourcebooking.shared.error.ErrorCategory;

public class ResourceNameTakenException extends ApplicationException {

  public ResourceNameTakenException() {
    super(
        ErrorCategory.CONFLICT,
        "resource-name-taken",
        "An active resource with this name already exists in the organization");
  }
}

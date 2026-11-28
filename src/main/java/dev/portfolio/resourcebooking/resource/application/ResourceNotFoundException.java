package dev.portfolio.resourcebooking.resource.application;

import dev.portfolio.resourcebooking.shared.error.ApplicationException;
import dev.portfolio.resourcebooking.shared.error.ErrorCategory;

/** No such resource in this organization (it may exist in another one; that is not revealed). */
public class ResourceNotFoundException extends ApplicationException {

  public ResourceNotFoundException() {
    super(ErrorCategory.NOT_FOUND, "resource-not-found", "Resource not found");
  }
}

package dev.portfolio.resourcebooking.resource.domain;

import dev.portfolio.resourcebooking.shared.error.ApplicationException;
import dev.portfolio.resourcebooking.shared.error.ErrorCategory;

public class ResourceArchivedException extends ApplicationException {

  public ResourceArchivedException() {
    super(
        ErrorCategory.BUSINESS_RULE,
        "resource-archived",
        "The resource is archived and can no longer be changed or booked");
  }
}

package dev.portfolio.resourcebooking.booking.application;

import dev.portfolio.resourcebooking.shared.error.ApplicationException;
import dev.portfolio.resourcebooking.shared.error.ErrorCategory;

/** The resource is archived. Same code as the resource module uses for archived resources. */
public class ResourceNotBookableException extends ApplicationException {

  public ResourceNotBookableException() {
    super(
        ErrorCategory.BUSINESS_RULE,
        "resource-archived",
        "The resource is archived and can no longer be booked");
  }
}

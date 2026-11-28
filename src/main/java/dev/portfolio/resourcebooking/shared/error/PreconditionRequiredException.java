package dev.portfolio.resourcebooking.shared.error;

/** A modifying request must be conditional ({@code If-Match}) but was not ({@code 428}). */
public class PreconditionRequiredException extends ApplicationException {

  public PreconditionRequiredException() {
    super(
        ErrorCategory.PRECONDITION_REQUIRED,
        "precondition-required",
        "Send the If-Match header with the ETag of the version you are modifying");
  }
}

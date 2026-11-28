package dev.portfolio.resourcebooking.shared.error;

/** The client's {@code If-Match} version is no longer the current one ({@code 412}). */
public class PreconditionFailedException extends ApplicationException {

  public PreconditionFailedException() {
    super(
        ErrorCategory.PRECONDITION_FAILED,
        "precondition-failed",
        "The resource has changed since you read it. Fetch it again and retry.");
  }
}

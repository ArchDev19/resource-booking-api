package dev.portfolio.resourcebooking.shared.error;

import java.util.Objects;

/**
 * Base class for expected, client-caused failures.
 *
 * <p>Each subclass carries a stable machine-readable {@code code} (e.g. {@code
 * email-already-registered}) that clients can branch on. The code is part of the API contract. The
 * message is human-readable, is returned as the Problem Details {@code detail}, and must never
 * contain secrets or internal data.
 */
public abstract class ApplicationException extends RuntimeException {

  private final ErrorCategory category;
  private final String code;

  protected ApplicationException(ErrorCategory category, String code, String message) {
    super(message);
    this.category = Objects.requireNonNull(category);
    this.code = Objects.requireNonNull(code);
  }

  public ErrorCategory category() {
    return category;
  }

  public String code() {
    return code;
  }
}

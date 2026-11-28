package dev.portfolio.resourcebooking.shared.error;

/**
 * Transport-agnostic classification of application errors.
 *
 * <p>Business code says <em>what kind</em> of failure happened; only the web layer ({@link
 * GlobalExceptionHandler}) decides which HTTP status that maps to. This keeps HTTP out of the
 * domain and application layers.
 */
public enum ErrorCategory {
  /** Input is syntactically valid but violates a rule on its own (e.g. weak password). */
  VALIDATION,
  /** Caller identity could not be established (bad credentials or token). */
  UNAUTHENTICATED,
  /** Caller is known but not allowed to perform the operation. */
  FORBIDDEN,
  /** The target does not exist, or the caller must not learn that it exists. */
  NOT_FOUND,
  /** The request clashes with the current state (duplicate, concurrent modification). */
  CONFLICT,
  /** The request is well-formed but breaks a business rule (e.g. booking policy). */
  BUSINESS_RULE,
  /** A conditional request's precondition (e.g. {@code If-Match}) does not hold. */
  PRECONDITION_FAILED,
  /** The operation must be made conditional (e.g. send {@code If-Match}), but it was not. */
  PRECONDITION_REQUIRED
}

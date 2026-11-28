package dev.portfolio.resourcebooking.shared.web;

import dev.portfolio.resourcebooking.shared.error.PreconditionFailedException;
import dev.portfolio.resourcebooking.shared.error.PreconditionRequiredException;
import java.util.Optional;

/**
 * Optimistic concurrency over HTTP (RFC 9110 §13.1.1). The ETag of a representation is its entity
 * {@code @Version}. Clients send it back in {@code If-Match} when they modify the resource, so an
 * update based on a stale read is rejected with {@code 412} instead of silently overwriting someone
 * else's change (the "lost update" problem).
 */
public final class ETags {

  private ETags() {}

  /** A strong ETag, e.g. {@code "3"}. */
  public static String of(long version) {
    return "\"" + version + "\"";
  }

  /**
   * Parses {@code If-Match}. Returns the expected version, or empty for {@code *} (matches any
   * current representation). A missing header is {@code 428}. Weak or malformed tags can never
   * match under strong comparison, so they are {@code 412}.
   */
  public static Optional<Long> expectedVersion(String ifMatch) {
    if (ifMatch == null || ifMatch.isBlank()) {
      throw new PreconditionRequiredException();
    }
    String value = ifMatch.strip();
    if (value.equals("*")) {
      return Optional.empty();
    }
    if (value.length() < 3 || !value.startsWith("\"") || !value.endsWith("\"")) {
      throw new PreconditionFailedException();
    }
    try {
      return Optional.of(Long.parseLong(value.substring(1, value.length() - 1)));
    } catch (NumberFormatException ex) {
      throw new PreconditionFailedException();
    }
  }
}

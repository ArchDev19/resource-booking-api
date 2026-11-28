package dev.portfolio.resourcebooking.resource.domain;

import java.util.Objects;

/**
 * The editable attributes of a resource, validated as a whole. Creating and fully updating a
 * resource both take one of these, so the two paths cannot drift apart.
 *
 * @param capacity people it holds; {@code null} when it does not apply (e.g. a projector)
 * @param requiresApproval bookings start as pending until a MANAGER approves them (phase 5)
 */
public record ResourceDetails(
    String name,
    ResourceType type,
    String description,
    String location,
    Integer capacity,
    boolean requiresApproval) {

  public static final int MAX_CAPACITY = 10_000;

  public ResourceDetails {
    name = Objects.requireNonNull(name, "name").strip();
    Objects.requireNonNull(type, "type");
    description = blankToNull(description);
    location = blankToNull(location);
    if (name.isEmpty()) {
      throw new InvalidResourceException("name must not be blank");
    }
    if (capacity != null && (capacity < 1 || capacity > MAX_CAPACITY)) {
      throw new InvalidResourceException("capacity must be between 1 and " + MAX_CAPACITY);
    }
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value.strip();
  }
}

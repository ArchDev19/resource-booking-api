package dev.portfolio.resourcebooking.resource.domain;

/**
 * Optional criteria for listing resources; {@code null} means "no restriction".
 *
 * @param query case-insensitive substring of the name
 */
public record ResourceFilter(
    ResourceType type,
    String query,
    Integer minCapacity,
    Boolean requiresApproval,
    ResourceStatus status) {

  public ResourceFilter {
    query = query == null || query.isBlank() ? null : query.strip();
    status = status == null ? ResourceStatus.ACTIVE : status;
  }

  public static ResourceFilter none() {
    return new ResourceFilter(null, null, null, null, null);
  }
}

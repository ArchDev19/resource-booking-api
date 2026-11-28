package dev.portfolio.resourcebooking.resource.domain;

import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;

/**
 * Builds the listing query from a {@link ResourceFilter} with the JPA Criteria API. Every value is
 * a bound parameter, so there is no SQL injection.
 *
 * <p>The organization predicate is always present: there is no way to build a query that is not
 * scoped to one tenant.
 */
public final class ResourceSpecifications {

  static final char LIKE_ESCAPE = '\\';

  private ResourceSpecifications() {}

  public static Specification<BookableResource> matching(
      UUID organizationId, ResourceFilter filter) {
    return (root, query, cb) -> {
      List<Predicate> predicates = new ArrayList<>();
      predicates.add(cb.equal(root.get("organizationId"), organizationId));
      switch (filter.status()) {
        case ACTIVE -> predicates.add(cb.isNull(root.get("archivedAt")));
        case ARCHIVED -> predicates.add(cb.isNotNull(root.get("archivedAt")));
        case ALL -> {
          // no restriction
        }
      }
      if (filter.type() != null) {
        predicates.add(cb.equal(root.get("type"), filter.type()));
      }
      if (filter.query() != null) {
        predicates.add(
            cb.like(cb.lower(root.get("name")), containsPattern(filter.query()), LIKE_ESCAPE));
      }
      if (filter.minCapacity() != null) {
        predicates.add(cb.greaterThanOrEqualTo(root.get("capacity"), filter.minCapacity()));
      }
      if (filter.requiresApproval() != null) {
        predicates.add(cb.equal(root.get("requiresApproval"), filter.requiresApproval()));
      }
      return cb.and(predicates.toArray(Predicate[]::new));
    };
  }

  /**
   * {@code %} and {@code _} typed by the user are matched literally. Without escaping, a search for
   * {@code "%"} would match every row, and {@code "_"} any single character.
   */
  static String containsPattern(String term) {
    String escaped =
        term.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    return "%" + escaped + "%";
  }
}

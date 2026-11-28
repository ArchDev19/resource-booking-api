package dev.portfolio.resourcebooking.shared.web;

import dev.portfolio.resourcebooking.shared.error.ApplicationException;
import dev.portfolio.resourcebooking.shared.error.ErrorCategory;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Sort;

/**
 * Turns a client {@code sort} parameter such as {@code name,-capacity} into a {@link Sort}, against
 * a <b>whitelist</b> that maps public field names to entity properties.
 *
 * <ul>
 *   <li>Unknown fields are rejected with {@code 400 invalid-sort}, never passed to the database. An
 *       arbitrary sort property could expose internal columns, cause a 500, or force a slow,
 *       unindexed sort.
 *   <li>The public names are decoupled from the entity, so a field can be renamed internally
 *       without breaking clients.
 *   <li>A unique tie-breaker is always appended, so pages are deterministic: no duplicated or
 *       skipped rows between pages when sort values are equal.
 * </ul>
 */
public final class SortParser {

  private final Map<String, String> allowed;
  private final Sort defaultSort;
  private final String tieBreaker;

  /**
   * @param allowed public field name → entity property
   * @param defaultSort used when the client sends no {@code sort}
   * @param tieBreaker unique entity property appended last (usually {@code id})
   */
  public SortParser(Map<String, String> allowed, Sort defaultSort, String tieBreaker) {
    this.allowed = Map.copyOf(allowed);
    this.defaultSort = defaultSort;
    this.tieBreaker = tieBreaker;
  }

  /** Each element is a field name, optionally prefixed with {@code -} for descending order. */
  public Sort parse(List<String> fields) {
    if (fields == null || fields.stream().allMatch(String::isBlank)) {
      return defaultSort.and(Sort.by(tieBreaker));
    }
    List<Sort.Order> orders = new ArrayList<>();
    Set<String> seen = new LinkedHashSet<>();
    for (String raw : fields) {
      String field = raw.strip();
      if (field.isEmpty()) {
        continue;
      }
      boolean descending = field.startsWith("-");
      String name = descending ? field.substring(1) : field;
      String property = allowed.get(name);
      if (property == null || !seen.add(name)) {
        throw new InvalidSortException(name, allowed.keySet());
      }
      orders.add(descending ? Sort.Order.desc(property) : Sort.Order.asc(property));
    }
    orders.add(Sort.Order.asc(tieBreaker));
    return Sort.by(orders);
  }

  public static class InvalidSortException extends ApplicationException {
    InvalidSortException(String field, Set<String> allowed) {
      super(
          ErrorCategory.VALIDATION,
          "invalid-sort",
          "Cannot sort by '%s' (or it is repeated). Allowed: %s"
              .formatted(abbreviate(field), String.join(", ", allowed.stream().sorted().toList())));
    }

    /** The field is echoed back to the client; keep the message short whatever they sent. */
    private static String abbreviate(String field) {
      return field.length() <= 40 ? field : field.substring(0, 40) + "...";
    }
  }
}

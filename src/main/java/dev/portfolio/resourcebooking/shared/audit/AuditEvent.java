package dev.portfolio.resourcebooking.shared.audit;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Something worth recording happened in an organization. Use cases publish it with Spring's {@code
 * ApplicationEventPublisher}; the audit module listens and stores it in the same transaction.
 *
 * <p>This record is the whole contract between the business modules and the audit module. Business
 * modules don't know how or where events are stored, and the audit module doesn't know any business
 * module.
 *
 * @param action dotted, lower-case verb such as {@code booking.approved}
 * @param details small, non-sensitive facts (ids, statuses, times) as strings; never secrets or
 *     free-form personal data
 */
public record AuditEvent(
    UUID organizationId,
    UUID actorId,
    String action,
    String entityType,
    UUID entityId,
    Map<String, String> details) {

  private static final Pattern ACTION = Pattern.compile("^[a-z]+(-[a-z]+)*\\.[a-z]+(-[a-z]+)*$");

  public AuditEvent {
    Objects.requireNonNull(organizationId, "organizationId");
    Objects.requireNonNull(actorId, "actorId");
    Objects.requireNonNull(entityType, "entityType");
    Objects.requireNonNull(entityId, "entityId");
    if (action == null || !ACTION.matcher(action).matches()) {
      throw new IllegalArgumentException("Invalid audit action: " + action);
    }
    details = details == null ? Map.of() : Map.copyOf(details);
  }

  public static AuditEvent of(
      UUID organizationId, UUID actorId, String action, String entityType, UUID entityId) {
    return new AuditEvent(organizationId, actorId, action, entityType, entityId, Map.of());
  }

  /** Returns a copy with one more detail; {@code null} values are skipped. */
  public AuditEvent with(String key, Object value) {
    if (value == null) {
      return this;
    }
    Map<String, String> copy = new HashMap<>(details);
    copy.put(key, value.toString());
    return new AuditEvent(organizationId, actorId, action, entityType, entityId, copy);
  }
}

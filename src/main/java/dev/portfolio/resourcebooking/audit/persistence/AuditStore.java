package dev.portfolio.resourcebooking.audit.persistence;

import dev.portfolio.resourcebooking.audit.application.AuditEntry;
import dev.portfolio.resourcebooking.audit.application.AuditFilter;
import dev.portfolio.resourcebooking.shared.audit.AuditEvent;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Plain JDBC instead of JPA: audit rows are written once and never updated, so an entity, dirty
 * checking and a version column would add nothing. {@code JdbcTemplate} joins the surrounding JPA
 * transaction (same connection), so an audit row commits or rolls back with the change it records.
 *
 * <p>Queries are built from a fixed set of optional predicates. Every value is a bound parameter.
 */
@Repository
public class AuditStore {

  private static final TypeReference<Map<String, String>> DETAILS = new TypeReference<>() {};

  private final JdbcTemplate jdbc;
  private final JsonMapper json;

  AuditStore(JdbcTemplate jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  public void insert(AuditEvent event, Instant occurredAt, String requestId) {
    jdbc.update(
        """
        INSERT INTO audit_event (id, organization_id, actor_id, action, entity_type, entity_id,
                                 occurred_at, request_id, details)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb))
        """,
        UUID.randomUUID(),
        event.organizationId(),
        event.actorId(),
        event.action(),
        event.entityType(),
        event.entityId(),
        Timestamp.from(occurredAt),
        requestId,
        json.writeValueAsString(event.details()));
  }

  /** Newest first; the id breaks ties between events of the same transaction. */
  public Page<AuditEntry> search(UUID organizationId, AuditFilter filter, Pageable pageable) {
    List<Object> params = new ArrayList<>();
    StringBuilder where = new StringBuilder(" WHERE organization_id = ?");
    params.add(organizationId);
    append(where, params, " AND entity_type = ?", filter.entityType());
    append(where, params, " AND entity_id = ?", filter.entityId());
    append(where, params, " AND actor_id = ?", filter.actorId());
    append(where, params, " AND action = ?", filter.action());
    append(where, params, " AND occurred_at >= ?", toTimestamp(filter.from()));
    append(where, params, " AND occurred_at < ?", toTimestamp(filter.to()));

    Long total =
        jdbc.queryForObject(
            "SELECT count(*) FROM audit_event" + where, Long.class, params.toArray());
    List<Object> pageParams = new ArrayList<>(params);
    pageParams.add(pageable.getPageSize());
    pageParams.add(pageable.getOffset());
    List<AuditEntry> content =
        jdbc.query(
            """
            SELECT id, actor_id, action, entity_type, entity_id, occurred_at, request_id,
                   details::text AS details
            FROM audit_event\
            """
                + where
                + " ORDER BY occurred_at DESC, id DESC LIMIT ? OFFSET ?",
            this::mapRow,
            pageParams.toArray());
    return new PageImpl<>(content, pageable, total == null ? 0 : total);
  }

  private static void append(
      StringBuilder where, List<Object> params, String clause, Object value) {
    if (value != null) {
      where.append(clause);
      params.add(value);
    }
  }

  private static Timestamp toTimestamp(Instant instant) {
    return instant == null ? null : Timestamp.from(instant);
  }

  private AuditEntry mapRow(ResultSet rs, int rowNum) throws SQLException {
    return new AuditEntry(
        rs.getObject("id", UUID.class),
        rs.getObject("actor_id", UUID.class),
        rs.getString("action"),
        rs.getString("entity_type"),
        rs.getObject("entity_id", UUID.class),
        rs.getTimestamp("occurred_at").toInstant(),
        rs.getString("request_id"),
        json.readValue(rs.getString("details"), DETAILS));
  }
}

package dev.portfolio.resourcebooking.audit.application;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** A stored audit event, as read back. */
public record AuditEntry(
    UUID id,
    UUID actorId,
    String action,
    String entityType,
    UUID entityId,
    Instant occurredAt,
    String requestId,
    Map<String, String> details) {}

package dev.portfolio.resourcebooking.audit.application;

import java.time.Instant;
import java.util.UUID;

/** Optional criteria; {@code null} means "any". {@code from} is inclusive, {@code to} exclusive. */
public record AuditFilter(
    String entityType, UUID entityId, UUID actorId, String action, Instant from, Instant to) {}

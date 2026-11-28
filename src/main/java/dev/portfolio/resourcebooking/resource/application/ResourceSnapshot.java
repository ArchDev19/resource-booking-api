package dev.portfolio.resourcebooking.resource.application;

import java.util.UUID;

/** What other modules (bookings) need to know about a resource, without the entity itself. */
public record ResourceSnapshot(UUID id, String name, boolean requiresApproval, boolean archived) {}

package dev.portfolio.resourcebooking.identity.application;

import java.util.UUID;

/** The public view of a user that other modules may see. It never includes credentials. */
public record UserSummary(UUID id, String email, String displayName) {}

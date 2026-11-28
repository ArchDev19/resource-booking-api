package dev.portfolio.resourcebooking.organization.domain;

/** Read model: an organization together with the caller's role in it. */
public record OrganizationMembership(Organization organization, MemberRole role) {}

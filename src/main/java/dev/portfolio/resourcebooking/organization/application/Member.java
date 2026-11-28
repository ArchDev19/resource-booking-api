package dev.portfolio.resourcebooking.organization.application;

import dev.portfolio.resourcebooking.identity.application.UserSummary;
import dev.portfolio.resourcebooking.organization.domain.MemberRole;
import dev.portfolio.resourcebooking.organization.domain.Membership;
import java.time.Instant;
import java.util.UUID;

/** A membership decorated with the user's public data. */
public record Member(
    UUID userId, String email, String displayName, MemberRole role, Instant joinedAt) {

  static Member of(Membership membership, UserSummary user) {
    return new Member(
        membership.getUserId(),
        user.email(),
        user.displayName(),
        membership.getRole(),
        membership.getCreatedAt());
  }
}

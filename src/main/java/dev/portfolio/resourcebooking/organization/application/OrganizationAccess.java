package dev.portfolio.resourcebooking.organization.application;

import dev.portfolio.resourcebooking.organization.domain.MemberRole;
import dev.portfolio.resourcebooking.organization.domain.Membership;
import dev.portfolio.resourcebooking.organization.domain.MembershipRepository;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The single authorization check for tenant data, and the public entry point other modules (such as
 * resources and bookings) use to authorize a caller (ADR-0004).
 *
 * <ul>
 *   <li>Not a member → {@link OrganizationNotFoundException} (404). An outsider cannot tell an
 *       organization they don't belong to from one that doesn't exist.
 *   <li>Member, but role too low → {@link InsufficientRoleException} (403).
 * </ul>
 *
 * <p>The role is read from the database on every call, not from the JWT. Revoking a membership
 * therefore takes effect on the very next request.
 */
@Component
public class OrganizationAccess {

  private final MembershipRepository memberships;

  OrganizationAccess(MembershipRepository memberships) {
    this.memberships = memberships;
  }

  /**
   * Checks that the user has at least {@code required} in the organization and returns their actual
   * role.
   */
  @Transactional(readOnly = true)
  public MemberRole require(UUID organizationId, UUID userId, MemberRole required) {
    return requireMembership(organizationId, userId, required).getRole();
  }

  Membership requireMembership(UUID organizationId, UUID userId, MemberRole required) {
    Membership membership =
        memberships
            .findByOrganizationIdAndUserId(organizationId, userId)
            .orElseThrow(OrganizationNotFoundException::new);
    if (!membership.has(required)) {
      throw new InsufficientRoleException(required);
    }
    return membership;
  }
}

package dev.portfolio.resourcebooking.organization.application;

import dev.portfolio.resourcebooking.identity.application.UserDirectory;
import dev.portfolio.resourcebooking.identity.application.UserSummary;
import dev.portfolio.resourcebooking.organization.domain.MemberRole;
import dev.portfolio.resourcebooking.organization.domain.Membership;
import dev.portfolio.resourcebooking.organization.domain.MembershipRepository;
import dev.portfolio.resourcebooking.organization.domain.OrganizationRepository;
import dev.portfolio.resourcebooking.shared.audit.AuditEvent;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Use cases on the members of an organization.
 *
 * <p><b>Invariant:</b> an organization always keeps at least one ADMIN. Checking it is a
 * read-then-write, which is racy under concurrency: two admins leaving at the same time would each
 * see the other one and both succeed (write skew). Every operation that can remove an admin first
 * locks the organization row ({@link OrganizationRepository#findByIdForUpdate}), so those
 * operations are serialized per organization. Covered by {@code LastAdminConcurrencyIT}.
 */
@Service
public class MembershipService {

  private static final Logger log = LoggerFactory.getLogger(MembershipService.class);

  private final MembershipRepository memberships;
  private final OrganizationRepository organizations;
  private final OrganizationAccess access;
  private final UserDirectory userDirectory;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  MembershipService(
      MembershipRepository memberships,
      OrganizationRepository organizations,
      OrganizationAccess access,
      UserDirectory userDirectory,
      ApplicationEventPublisher events,
      Clock clock) {
    this.memberships = memberships;
    this.organizations = organizations;
    this.access = access;
    this.userDirectory = userDirectory;
    this.events = events;
    this.clock = clock;
  }

  /** Two queries per page whatever its size: memberships, then their users in one batch. */
  @Transactional(readOnly = true)
  public Page<Member> list(UUID organizationId, UUID callerId, Pageable pageable) {
    access.requireMembership(organizationId, callerId, MemberRole.MANAGER);
    Page<Membership> page = memberships.findByOrganizationId(organizationId, pageable);
    Map<UUID, UserSummary> users =
        userDirectory.findAllById(page.map(Membership::getUserId).getContent());
    return page.map(membership -> Member.of(membership, users.get(membership.getUserId())));
  }

  /**
   * Adds an existing account by email. There is no invitation flow yet (no email delivery), so the
   * user must already be registered.
   */
  @Transactional
  public Member add(UUID organizationId, UUID callerId, String email, MemberRole role) {
    access.requireMembership(organizationId, callerId, MemberRole.ADMIN);
    UserSummary user = userDirectory.findByEmail(email).orElseThrow(UnknownUserException::new);
    if (memberships.findByOrganizationIdAndUserId(organizationId, user.id()).isPresent()) {
      throw new AlreadyMemberException();
    }
    Membership membership = Membership.grant(organizationId, user.id(), role, clock.instant());
    try {
      memberships.saveAndFlush(membership);
    } catch (DataIntegrityViolationException ex) {
      throw new AlreadyMemberException();
    }
    events.publishEvent(
        AuditEvent.of(organizationId, callerId, "member.added", "member", user.id())
            .with("role", role));
    log.info(
        "Member added. organizationId={} userId={} role={} by={}",
        organizationId,
        user.id(),
        role,
        callerId);
    return Member.of(membership, user);
  }

  @Transactional
  public Member changeRole(
      UUID organizationId, UUID callerId, UUID targetUserId, MemberRole newRole) {
    lockOrganization(organizationId);
    access.requireMembership(organizationId, callerId, MemberRole.ADMIN);
    Membership target = findMember(organizationId, targetUserId);
    if (target.isAdmin() && newRole != MemberRole.ADMIN) {
      ensureAnotherAdminExists(organizationId);
    }
    MemberRole previousRole = target.getRole();
    target.changeRole(newRole);
    memberships.flush();
    events.publishEvent(
        AuditEvent.of(organizationId, callerId, "member.role-changed", "member", targetUserId)
            .with("from", previousRole)
            .with("to", newRole));
    log.info(
        "Member role changed. organizationId={} userId={} role={} by={}",
        organizationId,
        targetUserId,
        newRole,
        callerId);
    UserSummary user = userDirectory.findAllById(List.of(targetUserId)).get(targetUserId);
    return Member.of(target, user);
  }

  /** ADMINs may remove anyone; every member may remove themselves (leave the organization). */
  @Transactional
  public void remove(UUID organizationId, UUID callerId, UUID targetUserId) {
    lockOrganization(organizationId);
    MemberRole required = callerId.equals(targetUserId) ? MemberRole.MEMBER : MemberRole.ADMIN;
    access.requireMembership(organizationId, callerId, required);
    Membership target = findMember(organizationId, targetUserId);
    if (target.isAdmin()) {
      ensureAnotherAdminExists(organizationId);
    }
    memberships.delete(target);
    memberships.flush();
    String action = callerId.equals(targetUserId) ? "member.left" : "member.removed";
    events.publishEvent(
        AuditEvent.of(organizationId, callerId, action, "member", targetUserId)
            .with("role", target.getRole()));
    log.info(
        "Member removed. organizationId={} userId={} by={}",
        organizationId,
        targetUserId,
        callerId);
  }

  /**
   * Taken <em>before</em> any membership is read in the transaction, so every read that follows
   * sees the state committed by the previous lock holder.
   */
  private void lockOrganization(UUID organizationId) {
    organizations.findByIdForUpdate(organizationId).orElseThrow(OrganizationNotFoundException::new);
  }

  private Membership findMember(UUID organizationId, UUID userId) {
    return memberships
        .findByOrganizationIdAndUserId(organizationId, userId)
        .orElseThrow(MemberNotFoundException::new);
  }

  private void ensureAnotherAdminExists(UUID organizationId) {
    if (memberships.countByOrganizationIdAndRole(organizationId, MemberRole.ADMIN) <= 1) {
      throw new LastAdminException();
    }
  }
}

package dev.portfolio.resourcebooking.organization.application;

import dev.portfolio.resourcebooking.organization.domain.BookingPolicy;
import dev.portfolio.resourcebooking.organization.domain.MemberRole;
import dev.portfolio.resourcebooking.organization.domain.Membership;
import dev.portfolio.resourcebooking.organization.domain.MembershipRepository;
import dev.portfolio.resourcebooking.organization.domain.Organization;
import dev.portfolio.resourcebooking.organization.domain.OrganizationMembership;
import dev.portfolio.resourcebooking.organization.domain.OrganizationRepository;
import dev.portfolio.resourcebooking.shared.audit.AuditEvent;
import java.time.Clock;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Use cases on organizations and their booking policy. */
@Service
public class OrganizationService {

  private static final Logger log = LoggerFactory.getLogger(OrganizationService.class);

  private final OrganizationRepository organizations;
  private final MembershipRepository memberships;
  private final OrganizationAccess access;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  OrganizationService(
      OrganizationRepository organizations,
      MembershipRepository memberships,
      OrganizationAccess access,
      ApplicationEventPublisher events,
      Clock clock) {
    this.organizations = organizations;
    this.memberships = memberships;
    this.access = access;
    this.events = events;
    this.clock = clock;
  }

  /**
   * Creates an organization and makes the creator its first ADMIN, in one transaction: an
   * organization without an admin can never be observed.
   */
  @Transactional
  public Organization create(UUID creatorId, String name, String slug) {
    Organization organization = Organization.create(name, slug, clock.instant());
    if (organizations.existsBySlug(organization.getSlug())) {
      throw new SlugAlreadyTakenException();
    }
    try {
      organizations.saveAndFlush(organization);
    } catch (DataIntegrityViolationException ex) {
      // Two concurrent creations with the same slug both passed the pre-check.
      throw new SlugAlreadyTakenException();
    }
    memberships.save(
        Membership.grant(organization.getId(), creatorId, MemberRole.ADMIN, clock.instant()));
    events.publishEvent(
        AuditEvent.of(
                organization.getId(),
                creatorId,
                "organization.created",
                "organization",
                organization.getId())
            .with("slug", organization.getSlug()));
    log.info("Organization created. organizationId={} adminId={}", organization.getId(), creatorId);
    return organization;
  }

  @Transactional(readOnly = true)
  public Organization get(UUID organizationId, UUID callerId) {
    access.requireMembership(organizationId, callerId, MemberRole.MEMBER);
    return organizations.findById(organizationId).orElseThrow(OrganizationNotFoundException::new);
  }

  /** Only the organizations the caller belongs to; there is no global list. */
  @Transactional(readOnly = true)
  public Page<OrganizationMembership> listForUser(UUID userId, Pageable pageable) {
    return organizations.findAllForUser(userId, pageable);
  }

  /**
   * Replaces the policy. Concurrent updates are detected by the {@code @Version} column and
   * rejected with {@code 409} instead of silently overwriting each other.
   */
  @Transactional
  public Organization changeBookingPolicy(
      UUID organizationId, UUID callerId, BookingPolicy newPolicy) {
    access.requireMembership(organizationId, callerId, MemberRole.ADMIN);
    Organization organization =
        organizations.findById(organizationId).orElseThrow(OrganizationNotFoundException::new);
    organization.changeBookingPolicy(newPolicy);
    // Flush now so the version bump (and any optimistic-lock conflict) happens inside this method
    // and the returned entity already carries the new version.
    organizations.flush();
    events.publishEvent(
        AuditEvent.of(
                organizationId,
                callerId,
                "organization.policy-changed",
                "organization",
                organizationId)
            .with("maxBookingMinutes", newPolicy.maxBookingMinutes())
            .with("minNoticeMinutes", newPolicy.minNoticeMinutes())
            .with("maxAdvanceDays", newPolicy.maxAdvanceDays())
            .with("cancellationNoticeMinutes", newPolicy.cancellationNoticeMinutes()));
    log.info("Booking policy changed. organizationId={} by={}", organizationId, callerId);
    return organization;
  }
}

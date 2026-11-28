package dev.portfolio.resourcebooking.resource.application;

import dev.portfolio.resourcebooking.organization.application.OrganizationAccess;
import dev.portfolio.resourcebooking.organization.domain.MemberRole;
import dev.portfolio.resourcebooking.resource.domain.BookableResource;
import dev.portfolio.resourcebooking.resource.domain.BookableResourceRepository;
import dev.portfolio.resourcebooking.resource.domain.ResourceDetails;
import dev.portfolio.resourcebooking.resource.domain.ResourceFilter;
import dev.portfolio.resourcebooking.resource.domain.ResourceSpecifications;
import dev.portfolio.resourcebooking.resource.domain.ResourceStatus;
import dev.portfolio.resourcebooking.shared.audit.AuditEvent;
import dev.portfolio.resourcebooking.shared.error.PreconditionFailedException;
import java.time.Clock;
import java.util.Optional;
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
 * Use cases on bookable resources. Every method authorizes through {@link OrganizationAccess} first
 * and loads resources by {@code (id, organizationId)}, so a resource id from another tenant behaves
 * exactly like an unknown id.
 *
 * <p>MEMBERs can browse active resources; MANAGERs create, edit and archive them, and can also see
 * archived ones.
 */
@Service
public class ResourceService {

  private static final Logger log = LoggerFactory.getLogger(ResourceService.class);
  private static final String ACTIVE_NAME_CONSTRAINT = "uk_bookable_resource_active_name";

  private final BookableResourceRepository resources;
  private final OrganizationAccess access;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  ResourceService(
      BookableResourceRepository resources,
      OrganizationAccess access,
      ApplicationEventPublisher events,
      Clock clock) {
    this.resources = resources;
    this.access = access;
    this.events = events;
    this.clock = clock;
  }

  @Transactional
  public BookableResource create(UUID organizationId, UUID callerId, ResourceDetails details) {
    access.require(organizationId, callerId, MemberRole.MANAGER);
    BookableResource resource = BookableResource.create(organizationId, details, clock.instant());
    ensureNameAvailable(organizationId, details.name(), resource.getId());
    saveAndFlush(resource);
    publish(resource, callerId, "resource.created");
    log.info(
        "Resource created. organizationId={} resourceId={} by={}",
        organizationId,
        resource.getId(),
        callerId);
    return resource;
  }

  @Transactional(readOnly = true)
  public BookableResource get(UUID organizationId, UUID callerId, UUID resourceId) {
    access.require(organizationId, callerId, MemberRole.MEMBER);
    return find(organizationId, resourceId);
  }

  @Transactional(readOnly = true)
  public Page<BookableResource> list(
      UUID organizationId, UUID callerId, ResourceFilter filter, Pageable pageable) {
    MemberRole required =
        filter.status() == ResourceStatus.ACTIVE ? MemberRole.MEMBER : MemberRole.MANAGER;
    access.require(organizationId, callerId, required);
    return resources.findAll(ResourceSpecifications.matching(organizationId, filter), pageable);
  }

  /**
   * Full replacement, conditional on the version the client last read ({@code If-Match}). The
   * explicit comparison gives a clear {@code 412} for stale clients; {@code @Version} still catches
   * the remaining race between this check and the commit ({@code 409}).
   *
   * @param expectedVersion empty for {@code If-Match: *}
   */
  @Transactional
  public BookableResource update(
      UUID organizationId,
      UUID callerId,
      UUID resourceId,
      Optional<Long> expectedVersion,
      ResourceDetails details) {
    access.require(organizationId, callerId, MemberRole.MANAGER);
    BookableResource resource = find(organizationId, resourceId);
    if (expectedVersion.isPresent() && expectedVersion.get() != resource.getVersion()) {
      throw new PreconditionFailedException();
    }
    ensureNameAvailable(organizationId, details.name(), resourceId);
    resource.update(details, clock.instant());
    saveAndFlush(resource);
    publish(resource, callerId, "resource.updated");
    log.info(
        "Resource updated. organizationId={} resourceId={} by={}",
        organizationId,
        resourceId,
        callerId);
    return resource;
  }

  /** Soft delete. Idempotent: archiving twice is not an error. */
  @Transactional
  public void archive(UUID organizationId, UUID callerId, UUID resourceId) {
    access.require(organizationId, callerId, MemberRole.MANAGER);
    BookableResource resource = find(organizationId, resourceId);
    if (!resource.isArchived()) {
      resource.archive(clock.instant());
      publish(resource, callerId, "resource.archived");
      log.info(
          "Resource archived. organizationId={} resourceId={} by={}",
          organizationId,
          resourceId,
          callerId);
    }
  }

  private void publish(BookableResource resource, UUID callerId, String action) {
    events.publishEvent(
        AuditEvent.of(resource.getOrganizationId(), callerId, action, "resource", resource.getId())
            .with("name", resource.getName())
            .with("requiresApproval", resource.isRequiresApproval()));
  }

  private BookableResource find(UUID organizationId, UUID resourceId) {
    return resources
        .findByIdAndOrganizationId(resourceId, organizationId)
        .orElseThrow(ResourceNotFoundException::new);
  }

  private void ensureNameAvailable(UUID organizationId, String name, UUID excludedId) {
    if (resources.existsActiveName(organizationId, name, excludedId)) {
      throw new ResourceNameTakenException();
    }
  }

  /**
   * The partial unique index settles the race in which two requests pass the pre-check. Other
   * integrity violations are real bugs and are not disguised as a name conflict.
   */
  private void saveAndFlush(BookableResource resource) {
    try {
      resources.saveAndFlush(resource);
    } catch (DataIntegrityViolationException ex) {
      String cause = String.valueOf(ex.getMostSpecificCause().getMessage());
      if (cause.contains(ACTIVE_NAME_CONSTRAINT)) {
        throw new ResourceNameTakenException();
      }
      throw ex;
    }
  }
}

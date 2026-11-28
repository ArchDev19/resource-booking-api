package dev.portfolio.resourcebooking.booking.application;

import dev.portfolio.resourcebooking.booking.domain.Availability;
import dev.portfolio.resourcebooking.booking.domain.Booking;
import dev.portfolio.resourcebooking.booking.domain.BookingRules;
import dev.portfolio.resourcebooking.booking.domain.TimeSlot;
import dev.portfolio.resourcebooking.organization.application.OrganizationAccess;
import dev.portfolio.resourcebooking.organization.application.OrganizationDirectory;
import dev.portfolio.resourcebooking.organization.domain.BookingPolicy;
import dev.portfolio.resourcebooking.organization.domain.MemberRole;
import dev.portfolio.resourcebooking.resource.application.ResourceDirectory;
import dev.portfolio.resourcebooking.resource.application.ResourceNotFoundException;
import dev.portfolio.resourcebooking.resource.application.ResourceSnapshot;
import dev.portfolio.resourcebooking.shared.audit.AuditEvent;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Booking use cases. This layer orchestrates:
 *
 * <ol>
 *   <li>authorization (organization module),
 *   <li>loading facts from other modules (resource, policy),
 *   <li>domain behavior ({@link Booking}),
 *   <li>persistence through the {@link BookingRepository} port.
 * </ol>
 *
 * <p>Visibility: a MEMBER sees and cancels only their own bookings; a MANAGER sees all bookings of
 * the organization, approves, rejects and cancels any of them.
 */
@Service
public class BookingService {

  private static final Logger log = LoggerFactory.getLogger(BookingService.class);

  private final BookingRepository bookings;
  private final OrganizationAccess access;
  private final OrganizationDirectory organizations;
  private final ResourceDirectory resources;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  BookingService(
      BookingRepository bookings,
      OrganizationAccess access,
      OrganizationDirectory organizations,
      ResourceDirectory resources,
      ApplicationEventPublisher events,
      Clock clock) {
    this.bookings = bookings;
    this.access = access;
    this.organizations = organizations;
    this.resources = resources;
    this.events = events;
    this.clock = clock;
  }

  /**
   * Books a resource. It is PENDING when the resource requires approval, unless the requester is a
   * MANAGER, who could approve it anyway. The no-overlap rule is enforced by the database on insert
   * ({@code 409 slot-unavailable}).
   */
  @Transactional
  public Booking create(
      UUID organizationId, UUID callerId, UUID resourceId, TimeSlot slot, String purpose) {
    MemberRole role = access.require(organizationId, callerId, MemberRole.MEMBER);
    ResourceSnapshot resource =
        resources.find(organizationId, resourceId).orElseThrow(ResourceNotFoundException::new);
    if (resource.archived()) {
      throw new ResourceNotBookableException();
    }
    boolean needsApproval = resource.requiresApproval() && !role.includes(MemberRole.MANAGER);
    Booking booking =
        Booking.request(
            organizationId,
            resourceId,
            callerId,
            slot,
            purpose,
            rulesOf(organizationId),
            needsApproval,
            clock.instant());
    bookings.insert(booking);
    events.publishEvent(
        audit(booking, callerId, "booking.created")
            .with("resourceId", resourceId)
            .with("start", slot.start())
            .with("end", slot.end()));
    log.info(
        "Booking created. organizationId={} bookingId={} resourceId={} status={} by={}",
        organizationId,
        booking.id(),
        resourceId,
        booking.status(),
        callerId);
    return booking;
  }

  @Transactional(readOnly = true)
  public Booking get(UUID organizationId, UUID callerId, UUID bookingId) {
    MemberRole role = access.require(organizationId, callerId, MemberRole.MEMBER);
    return findVisible(organizationId, callerId, role, bookingId);
  }

  /** Members are silently restricted to their own bookings; managers may search everything. */
  @Transactional(readOnly = true)
  public Page<Booking> search(UUID callerId, BookingQuery query, Pageable pageable) {
    MemberRole role = access.require(query.organizationId(), callerId, MemberRole.MEMBER);
    BookingQuery effective =
        role.includes(MemberRole.MANAGER) ? query : query.restrictedTo(callerId);
    return bookings.search(effective, pageable);
  }

  /**
   * Busy and free time of a resource. Any member may ask: it shows <em>when</em> the resource is
   * taken, never by whom.
   */
  @Transactional(readOnly = true)
  public Availability availability(
      UUID organizationId, UUID callerId, UUID resourceId, TimeSlot window, Duration minDuration) {
    access.require(organizationId, callerId, MemberRole.MEMBER);
    resources.find(organizationId, resourceId).orElseThrow(ResourceNotFoundException::new);
    return Availability.of(
        window, bookings.findHolding(organizationId, resourceId, window), minDuration);
  }

  @Transactional
  public Booking approve(UUID organizationId, UUID callerId, UUID bookingId) {
    access.require(organizationId, callerId, MemberRole.MANAGER);
    Booking booking = find(organizationId, bookingId);
    booking.approve(callerId, clock.instant());
    return saveTransition(booking, callerId, "booking.approved");
  }

  @Transactional
  public Booking reject(UUID organizationId, UUID callerId, UUID bookingId, String note) {
    access.require(organizationId, callerId, MemberRole.MANAGER);
    Booking booking = find(organizationId, bookingId);
    booking.reject(callerId, note, clock.instant());
    return saveTransition(booking, callerId, "booking.rejected");
  }

  @Transactional
  public Booking cancel(UUID organizationId, UUID callerId, UUID bookingId) {
    MemberRole role = access.require(organizationId, callerId, MemberRole.MEMBER);
    Booking booking = findVisible(organizationId, callerId, role, bookingId);
    booking.cancel(
        callerId, role.includes(MemberRole.MANAGER), rulesOf(organizationId), clock.instant());
    return saveTransition(booking, callerId, "booking.cancelled");
  }

  private Booking saveTransition(Booking booking, UUID callerId, String action) {
    bookings.update(booking);
    events.publishEvent(audit(booking, callerId, action));
    log.info(
        "Booking status changed. organizationId={} bookingId={} status={} by={}",
        booking.organizationId(),
        booking.id(),
        booking.status(),
        callerId);
    return booking;
  }

  /** Every booking event records the resulting status, so the trail reads as a state history. */
  private static AuditEvent audit(Booking booking, UUID actorId, String action) {
    return AuditEvent.of(booking.organizationId(), actorId, action, "booking", booking.id())
        .with("status", booking.status());
  }

  private Booking find(UUID organizationId, UUID bookingId) {
    return bookings.find(organizationId, bookingId).orElseThrow(BookingNotFoundException::new);
  }

  private Booking findVisible(UUID organizationId, UUID callerId, MemberRole role, UUID bookingId) {
    Booking booking = find(organizationId, bookingId);
    if (!role.includes(MemberRole.MANAGER) && !booking.isOwnedBy(callerId)) {
      throw new BookingNotFoundException();
    }
    return booking;
  }

  private BookingRules rulesOf(UUID organizationId) {
    BookingPolicy policy = organizations.bookingPolicyOf(organizationId);
    return new BookingRules(
        policy.maxBookingDuration(),
        policy.minNotice(),
        policy.maxAdvance(),
        policy.cancellationNotice());
  }
}

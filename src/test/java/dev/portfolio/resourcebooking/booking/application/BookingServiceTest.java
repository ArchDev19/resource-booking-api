package dev.portfolio.resourcebooking.booking.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.portfolio.resourcebooking.booking.domain.Booking;
import dev.portfolio.resourcebooking.booking.domain.BookingStatus;
import dev.portfolio.resourcebooking.booking.domain.SlotUnavailableException;
import dev.portfolio.resourcebooking.booking.domain.TimeSlot;
import dev.portfolio.resourcebooking.organization.application.InsufficientRoleException;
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
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;

/** Use-case tests against an in-memory fake of the persistence port. */
class BookingServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-01T08:00:00Z");
  private static final UUID ORG = UUID.randomUUID();
  private static final UUID MEMBER = UUID.randomUUID();
  private static final UUID OTHER_MEMBER = UUID.randomUUID();
  private static final UUID MANAGER = UUID.randomUUID();
  private static final UUID ROOM = UUID.randomUUID();
  private static final UUID APPROVAL_ROOM = UUID.randomUUID();
  private static final UUID OLD_ROOM = UUID.randomUUID();
  private static final TimeSlot SLOT =
      new TimeSlot(Instant.parse("2026-12-01T10:00:00Z"), Instant.parse("2026-12-01T11:00:00Z"));

  private final InMemoryBookingRepository bookings = new InMemoryBookingRepository();
  private final OrganizationAccess access = mock(OrganizationAccess.class);
  private final OrganizationDirectory organizations = mock(OrganizationDirectory.class);
  private final ResourceDirectory resources = mock(ResourceDirectory.class);
  private final List<Object> published = new ArrayList<>();
  private final BookingService service =
      new BookingService(
          bookings,
          access,
          organizations,
          resources,
          published::add,
          Clock.fixed(NOW, ZoneOffset.UTC));

  @BeforeEach
  void setUp() {
    givenRole(MEMBER, MemberRole.MEMBER);
    givenRole(OTHER_MEMBER, MemberRole.MEMBER);
    givenRole(MANAGER, MemberRole.MANAGER);
    when(access.require(eq(ORG), eq(MEMBER), eq(MemberRole.MANAGER)))
        .thenThrow(new InsufficientRoleException(MemberRole.MANAGER));
    when(organizations.bookingPolicyOf(ORG)).thenReturn(BookingPolicy.DEFAULT);
    givenResource(ROOM, false, false);
    givenResource(APPROVAL_ROOM, true, false);
    givenResource(OLD_ROOM, false, true);
  }

  private void givenRole(UUID user, MemberRole role) {
    when(access.require(eq(ORG), eq(user), eq(MemberRole.MEMBER))).thenReturn(role);
  }

  private void givenResource(UUID id, boolean approval, boolean archived) {
    when(resources.find(ORG, id))
        .thenReturn(Optional.of(new ResourceSnapshot(id, "R", approval, archived)));
  }

  @Test
  void memberBooksAFreeSlot() {
    Booking booking = service.create(ORG, MEMBER, ROOM, SLOT, "Planning");

    assertThat(booking.status()).isEqualTo(BookingStatus.CONFIRMED);
    assertThat(published)
        .singleElement()
        .isEqualTo(
            AuditEvent.of(ORG, MEMBER, "booking.created", "booking", booking.id())
                .with("status", BookingStatus.CONFIRMED)
                .with("resourceId", ROOM)
                .with("start", SLOT.start())
                .with("end", SLOT.end()));
  }

  @Test
  void failedBookingPublishesNoAuditEvent() {
    service.create(ORG, MEMBER, ROOM, SLOT, null);
    published.clear();

    assertThatThrownBy(() -> service.create(ORG, OTHER_MEMBER, ROOM, SLOT, null))
        .isInstanceOf(SlotUnavailableException.class);
    assertThat(published).isEmpty();
  }

  @Test
  void availabilityShowsBusyAndFreeTime() {
    service.create(ORG, MEMBER, ROOM, SLOT, null);
    TimeSlot day =
        new TimeSlot(Instant.parse("2026-12-01T09:00:00Z"), Instant.parse("2026-12-01T12:00:00Z"));

    var availability = service.availability(ORG, OTHER_MEMBER, ROOM, day, Duration.ofMinutes(30));

    assertThat(availability.busy()).extracting(b -> b.slot()).containsExactly(SLOT);
    assertThat(availability.free())
        .containsExactly(
            new TimeSlot(day.start(), SLOT.start()), new TimeSlot(SLOT.end(), day.end()));
  }

  @Test
  void approvalResourceMakesMembersWaitButNotManagers() {
    assertThat(service.create(ORG, MEMBER, APPROVAL_ROOM, SLOT, null).status())
        .isEqualTo(BookingStatus.PENDING);

    TimeSlot later =
        new TimeSlot(Instant.parse("2026-12-01T12:00:00Z"), Instant.parse("2026-12-01T13:00:00Z"));
    assertThat(service.create(ORG, MANAGER, APPROVAL_ROOM, later, null).status())
        .isEqualTo(BookingStatus.CONFIRMED);
  }

  @Test
  void overlappingBookingIsRejected() {
    service.create(ORG, MEMBER, ROOM, SLOT, null);

    assertThatThrownBy(() -> service.create(ORG, OTHER_MEMBER, ROOM, SLOT, null))
        .isInstanceOf(SlotUnavailableException.class);
  }

  @Test
  void cancelledBookingFreesTheSlot() {
    Booking first = service.create(ORG, MEMBER, ROOM, SLOT, null);
    service.cancel(ORG, MEMBER, first.id());

    assertThat(service.create(ORG, OTHER_MEMBER, ROOM, SLOT, null).status())
        .isEqualTo(BookingStatus.CONFIRMED);
  }

  @Test
  void unknownOrArchivedResourceCannotBeBooked() {
    when(resources.find(any(), any())).thenReturn(Optional.empty());
    givenResource(OLD_ROOM, false, true);

    assertThatThrownBy(() -> service.create(ORG, MEMBER, UUID.randomUUID(), SLOT, null))
        .isInstanceOf(ResourceNotFoundException.class);
    assertThatThrownBy(() -> service.create(ORG, MEMBER, OLD_ROOM, SLOT, null))
        .isInstanceOf(ResourceNotBookableException.class);
  }

  @Test
  void membersCannotSeeOrCancelOtherPeoplesBookings() {
    Booking booking = service.create(ORG, MEMBER, ROOM, SLOT, null);

    assertThatThrownBy(() -> service.get(ORG, OTHER_MEMBER, booking.id()))
        .isInstanceOf(BookingNotFoundException.class);
    assertThatThrownBy(() -> service.cancel(ORG, OTHER_MEMBER, booking.id()))
        .isInstanceOf(BookingNotFoundException.class);
    assertThat(service.get(ORG, MANAGER, booking.id()).id()).isEqualTo(booking.id());
  }

  @Test
  void memberSearchIsRestrictedToOwnBookingsEvenWhenAskingForSomeoneElse() {
    service.create(ORG, MEMBER, ROOM, SLOT, null);
    TimeSlot later =
        new TimeSlot(Instant.parse("2026-12-01T12:00:00Z"), Instant.parse("2026-12-01T13:00:00Z"));
    service.create(ORG, OTHER_MEMBER, ROOM, later, null);

    var asOther =
        new BookingQuery(ORG, MEMBER, null, null, null, null); // tries to read MEMBER's bookings
    assertThat(service.search(OTHER_MEMBER, asOther, Pageable.unpaged()).getContent())
        .extracting(Booking::bookedBy)
        .containsOnly(OTHER_MEMBER);
    assertThat(
            service
                .search(
                    MANAGER,
                    new BookingQuery(ORG, null, null, null, null, null),
                    Pageable.unpaged())
                .getTotalElements())
        .isEqualTo(2);
  }

  @Test
  void approvalRequiresManager() {
    Booking pending = service.create(ORG, MEMBER, APPROVAL_ROOM, SLOT, null);

    assertThatThrownBy(() -> service.approve(ORG, MEMBER, pending.id()))
        .isInstanceOf(InsufficientRoleException.class);
    assertThat(service.approve(ORG, MANAGER, pending.id()).status())
        .isEqualTo(BookingStatus.CONFIRMED);
  }

  @Test
  void rejectionPersistsTheNote() {
    Booking pending = service.create(ORG, MEMBER, APPROVAL_ROOM, SLOT, null);

    service.reject(ORG, MANAGER, pending.id(), "Maintenance");

    assertThat(service.get(ORG, MEMBER, pending.id()).snapshot().decisionNote())
        .isEqualTo("Maintenance");
  }

  @Test
  void bookingOfAnotherOrganizationIsNotFound() {
    Booking booking = service.create(ORG, MEMBER, ROOM, SLOT, null);
    UUID otherOrg = UUID.randomUUID();
    when(access.require(otherOrg, MANAGER, MemberRole.MANAGER)).thenReturn(MemberRole.ADMIN);

    assertThatThrownBy(() -> service.approve(otherOrg, MANAGER, booking.id()))
        .isInstanceOf(BookingNotFoundException.class);
  }
}

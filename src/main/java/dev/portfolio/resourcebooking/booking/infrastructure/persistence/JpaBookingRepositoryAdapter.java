package dev.portfolio.resourcebooking.booking.infrastructure.persistence;

import dev.portfolio.resourcebooking.booking.application.BookingQuery;
import dev.portfolio.resourcebooking.booking.application.BookingRepository;
import dev.portfolio.resourcebooking.booking.domain.Booking;
import dev.portfolio.resourcebooking.booking.domain.SlotUnavailableException;
import dev.portfolio.resourcebooking.booking.domain.TimeSlot;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;

/**
 * Adapter between the {@link BookingRepository} port and JPA.
 *
 * <p>Its key job is translating the PostgreSQL exclusion-constraint violation ({@code
 * ex_booking_no_overlap}, SQLSTATE 23P01) into the domain's {@link SlotUnavailableException}. Other
 * integrity errors are bugs and propagate unchanged.
 */
@Repository
class JpaBookingRepositoryAdapter implements BookingRepository {

  static final String NO_OVERLAP_CONSTRAINT = "ex_booking_no_overlap";

  /** Advisory-lock namespace for booking inserts (first key of the two-int lock form). */
  static final int BOOKING_LOCK_NAMESPACE = 5_001;

  private final BookingJpaRepository jpa;

  JpaBookingRepositoryAdapter(BookingJpaRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public void insert(Booking booking) {
    jpa.lockResourceForBooking(BOOKING_LOCK_NAMESPACE, booking.resourceId());
    try {
      // Flush now, so the constraint fires here and can be translated, not later at commit.
      jpa.saveAndFlush(BookingEntity.from(booking));
    } catch (DataIntegrityViolationException ex) {
      if (String.valueOf(ex.getMostSpecificCause().getMessage()).contains(NO_OVERLAP_CONSTRAINT)) {
        throw new SlotUnavailableException();
      }
      throw ex;
    }
  }

  /**
   * The entity was loaded by {@link #find} in this same transaction, so it is still managed and
   * carries the version read then. Flushing issues {@code UPDATE ... WHERE version = ?}; a
   * concurrent change makes it fail with an optimistic-locking error ({@code 409}).
   */
  @Override
  public void update(Booking booking) {
    BookingEntity entity =
        jpa.findById(booking.id())
            .orElseThrow(() -> new IllegalStateException("Booking vanished: " + booking.id()));
    entity.copyMutableState(booking.snapshot());
    jpa.flush();
  }

  @Override
  public Optional<Booking> find(UUID organizationId, UUID bookingId) {
    return jpa.findByIdAndOrganizationId(bookingId, organizationId).map(BookingEntity::toDomain);
  }

  @Override
  public Page<Booking> search(BookingQuery query, Pageable pageable) {
    return jpa.findAll(matching(query), pageable).map(BookingEntity::toDomain);
  }

  @Override
  public List<Booking> findHolding(UUID organizationId, UUID resourceId, TimeSlot window) {
    return jpa.findHolding(organizationId, resourceId, window.start(), window.end()).stream()
        .map(BookingEntity::toDomain)
        .toList();
  }

  private static Specification<BookingEntity> matching(BookingQuery q) {
    return (root, criteria, cb) -> {
      List<Predicate> predicates = new ArrayList<>();
      predicates.add(cb.equal(root.get("organizationId"), q.organizationId()));
      if (q.bookedBy() != null) {
        predicates.add(cb.equal(root.get("bookedBy"), q.bookedBy()));
      }
      if (q.resourceId() != null) {
        predicates.add(cb.equal(root.get("resourceId"), q.resourceId()));
      }
      if (q.status() != null) {
        predicates.add(cb.equal(root.get("status"), q.status()));
      }
      // Overlap with [from, to): starts before the window ends and ends after it starts.
      if (q.to() != null) {
        predicates.add(cb.lessThan(root.get("startsAt"), q.to()));
      }
      if (q.from() != null) {
        predicates.add(cb.greaterThan(root.get("endsAt"), q.from()));
      }
      return cb.and(predicates.toArray(Predicate[]::new));
    };
  }
}

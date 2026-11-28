package dev.portfolio.resourcebooking.booking.application;

import dev.portfolio.resourcebooking.booking.domain.Booking;
import dev.portfolio.resourcebooking.booking.domain.SlotUnavailableException;
import dev.portfolio.resourcebooking.booking.domain.TimeSlot;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Persistence port (hexagonal "driven" port). The use cases depend on this interface; the JPA
 * adapter in {@code booking.infrastructure} implements it. The use cases can therefore be tested
 * with an in-memory fake, and the domain never sees JPA.
 */
public interface BookingRepository {

  /**
   * Stores a new booking.
   *
   * @throws SlotUnavailableException if an active booking of the resource overlaps it
   */
  void insert(Booking booking);

  /** Persists a state change. Concurrent changes to the same booking fail optimistically. */
  void update(Booking booking);

  /** Scoped by organization: an id from another tenant is "not found". */
  Optional<Booking> find(UUID organizationId, UUID bookingId);

  Page<Booking> search(BookingQuery query, Pageable pageable);

  /** PENDING and CONFIRMED bookings of the resource that overlap {@code window}, by start. */
  List<Booking> findHolding(UUID organizationId, UUID resourceId, TimeSlot window);
}

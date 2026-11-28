package dev.portfolio.resourcebooking.booking.application;

import dev.portfolio.resourcebooking.booking.domain.Booking;
import dev.portfolio.resourcebooking.booking.domain.SlotUnavailableException;
import dev.portfolio.resourcebooking.booking.domain.TimeSlot;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

/**
 * Test double for the persistence port. It mimics the database's no-overlap rule so use cases can
 * be tested without PostgreSQL. The real rule is verified against PostgreSQL in the IT suite.
 */
class InMemoryBookingRepository implements BookingRepository {

  private final Map<UUID, Booking.Snapshot> rows = new LinkedHashMap<>();

  @Override
  public void insert(Booking booking) {
    boolean overlaps =
        rows.values().stream()
            .anyMatch(other ->
                other.resourceId().equals(booking.resourceId())
                    && other.status().holdsSlot()
                    && other.slot().overlaps(booking.slot()));
    if (overlaps) {
      throw new SlotUnavailableException();
    }
    rows.put(booking.id(), booking.snapshot());
  }

  @Override
  public void update(Booking booking) {
    rows.put(booking.id(), booking.snapshot());
  }

  @Override
  public Optional<Booking> find(UUID organizationId, UUID bookingId) {
    return Optional.ofNullable(rows.get(bookingId))
        .filter(s -> s.organizationId().equals(organizationId))
        .map(Booking::restore);
  }

  @Override
  public Page<Booking> search(BookingQuery q, Pageable pageable) {
    List<Booking> matches =
        rows.values().stream()
            .filter(s -> s.organizationId().equals(q.organizationId()))
            .filter(s -> q.bookedBy() == null || s.bookedBy().equals(q.bookedBy()))
            .filter(s -> q.resourceId() == null || s.resourceId().equals(q.resourceId()))
            .filter(s -> q.status() == null || s.status() == q.status())
            .sorted(Comparator.comparing(s -> s.slot().start()))
            .map(Booking::restore)
            .toList();
    return new PageImpl<>(matches, pageable, matches.size());
  }

  @Override
  public List<Booking> findHolding(UUID organizationId, UUID resourceId, TimeSlot window) {
    return rows.values().stream()
        .filter(s -> s.organizationId().equals(organizationId))
        .filter(s -> s.resourceId().equals(resourceId))
        .filter(s -> s.status().holdsSlot() && s.slot().overlaps(window))
        .sorted(Comparator.comparing(s -> s.slot().start()))
        .map(Booking::restore)
        .toList();
  }
}

package dev.portfolio.resourcebooking.booking.infrastructure.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface BookingJpaRepository
    extends JpaRepository<BookingEntity, UUID>, JpaSpecificationExecutor<BookingEntity> {

  Optional<BookingEntity> findByIdAndOrganizationId(UUID id, UUID organizationId);

  /**
   * Written to match the exclusion constraint's GiST index exactly (same range expression, same
   * partial predicate), so PostgreSQL can answer it with an index scan. A plain {@code starts_at <
   * ? AND ends_at > ?} could not use that index.
   */
  @Query(
      value =
          """
          SELECT * FROM booking
          WHERE organization_id = :organizationId
            AND resource_id = :resourceId
            AND status IN ('PENDING', 'CONFIRMED')
            AND tstzrange(starts_at, ends_at, '[)')
                && tstzrange(CAST(:from AS timestamptz), CAST(:to AS timestamptz), '[)')
          ORDER BY starts_at
          """,
      nativeQuery = true)
  List<BookingEntity> findHolding(
      @Param("organizationId") UUID organizationId,
      @Param("resourceId") UUID resourceId,
      @Param("from") Instant from,
      @Param("to") Instant to);

  /**
   * Transaction-scoped advisory lock on (namespace, resource). It is released automatically at
   * commit or rollback. The two-int form keeps booking locks in their own namespace; a hash
   * collision only serializes two unrelated resources, which is harmless.
   */
  @Query(
      value =
          "SELECT 1 FROM (SELECT pg_advisory_xact_lock(:namespace, hashtext(CAST(:resourceId AS"
              + " text)))) AS acquired",
      nativeQuery = true)
  int lockResourceForBooking(
      @Param("namespace") int namespace, @Param("resourceId") UUID resourceId);
}

package dev.portfolio.resourcebooking.booking.infrastructure.persistence;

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

package dev.portfolio.resourcebooking.resource.domain;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Lookups always include {@code organizationId}: a resource id alone never crosses tenants. */
public interface BookableResourceRepository
    extends JpaRepository<BookableResource, UUID>, JpaSpecificationExecutor<BookableResource> {

  Optional<BookableResource> findByIdAndOrganizationId(UUID id, UUID organizationId);

  /** Mirrors the partial unique index {@code uk_bookable_resource_active_name}. */
  @Query(
      """
      select count(r) > 0 from BookableResource r
      where r.organizationId = :organizationId
        and lower(r.name) = lower(:name)
        and r.archivedAt is null
        and r.id <> :excludedId
      """)
  boolean existsActiveName(
      @Param("organizationId") UUID organizationId,
      @Param("name") String name,
      @Param("excludedId") UUID excludedId);
}

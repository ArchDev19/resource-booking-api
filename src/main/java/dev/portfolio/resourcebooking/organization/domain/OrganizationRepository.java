package dev.portfolio.resourcebooking.organization.domain;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrganizationRepository extends JpaRepository<Organization, UUID> {

  boolean existsBySlug(String slug);

  /**
   * {@code SELECT ... FOR UPDATE} on the organization row. Membership changes take this lock first,
   * so they run one at a time per organization. This prevents the write-skew race in which two
   * concurrent requests each see "another admin still exists" and together remove the last one.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select o from Organization o where o.id = :id")
  Optional<Organization> findByIdForUpdate(@Param("id") UUID id);

  /**
   * Organizations the user belongs to, with their role, in one query (no N+1). Sorted by name, then
   * id, so paging is stable even when two organizations share a name.
   */
  @Query(
      value =
          """
          select new dev.portfolio.resourcebooking.organization.domain.OrganizationMembership(o, m.role)
          from Membership m join Organization o on o.id = m.organizationId
          where m.userId = :userId
          order by o.name, o.id
          """,
      countQuery = "select count(m) from Membership m where m.userId = :userId")
  Page<OrganizationMembership> findAllForUser(@Param("userId") UUID userId, Pageable pageable);
}

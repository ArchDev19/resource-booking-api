package dev.portfolio.resourcebooking.organization.domain;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/** Every method is scoped by {@code organizationId}: no query can cross tenants. */
public interface MembershipRepository extends JpaRepository<Membership, UUID> {

  Optional<Membership> findByOrganizationIdAndUserId(UUID organizationId, UUID userId);

  Page<Membership> findByOrganizationId(UUID organizationId, Pageable pageable);

  long countByOrganizationIdAndRole(UUID organizationId, MemberRole role);
}

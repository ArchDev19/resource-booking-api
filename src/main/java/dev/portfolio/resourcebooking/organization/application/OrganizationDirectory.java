package dev.portfolio.resourcebooking.organization.application;

import dev.portfolio.resourcebooking.organization.domain.BookingPolicy;
import dev.portfolio.resourcebooking.organization.domain.Organization;
import dev.portfolio.resourcebooking.organization.domain.OrganizationRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read-only port for other modules. It does not authorize: callers check access with {@link
 * OrganizationAccess} first.
 */
@Service
public class OrganizationDirectory {

  private final OrganizationRepository organizations;

  OrganizationDirectory(OrganizationRepository organizations) {
    this.organizations = organizations;
  }

  @Transactional(readOnly = true)
  public BookingPolicy bookingPolicyOf(UUID organizationId) {
    return organizations
        .findById(organizationId)
        .map(Organization::getBookingPolicy)
        .orElseThrow(OrganizationNotFoundException::new);
  }
}

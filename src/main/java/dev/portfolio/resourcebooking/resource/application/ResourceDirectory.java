package dev.portfolio.resourcebooking.resource.application;

import dev.portfolio.resourcebooking.resource.domain.BookableResource;
import dev.portfolio.resourcebooking.resource.domain.BookableResourceRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read-only port for other modules. Lookups are scoped by organization; it does not authorize, so
 * callers check access first.
 */
@Service
public class ResourceDirectory {

  private final BookableResourceRepository resources;

  ResourceDirectory(BookableResourceRepository resources) {
    this.resources = resources;
  }

  @Transactional(readOnly = true)
  public Optional<ResourceSnapshot> find(UUID organizationId, UUID resourceId) {
    return resources
        .findByIdAndOrganizationId(resourceId, organizationId)
        .map(ResourceDirectory::toSnapshot);
  }

  private static ResourceSnapshot toSnapshot(BookableResource resource) {
    return new ResourceSnapshot(
        resource.getId(), resource.getName(), resource.isRequiresApproval(), resource.isArchived());
  }
}

package dev.portfolio.resourcebooking.resource.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.portfolio.resourcebooking.organization.application.OrganizationAccess;
import dev.portfolio.resourcebooking.organization.domain.MemberRole;
import dev.portfolio.resourcebooking.resource.domain.BookableResource;
import dev.portfolio.resourcebooking.resource.domain.BookableResourceRepository;
import dev.portfolio.resourcebooking.resource.domain.ResourceDetails;
import dev.portfolio.resourcebooking.resource.domain.ResourceFilter;
import dev.portfolio.resourcebooking.resource.domain.ResourceStatus;
import dev.portfolio.resourcebooking.resource.domain.ResourceType;
import dev.portfolio.resourcebooking.shared.error.PreconditionFailedException;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;

class ResourceServiceTest {

  private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");
  private static final UUID ORG = UUID.randomUUID();
  private static final UUID CALLER = UUID.randomUUID();
  private static final ResourceDetails ORION =
      new ResourceDetails("Orion", ResourceType.ROOM, null, null, 8, false);

  private final BookableResourceRepository resources = mock(BookableResourceRepository.class);
  private final OrganizationAccess access = mock(OrganizationAccess.class);
  private final List<Object> published = new ArrayList<>();
  private final ResourceService service =
      new ResourceService(resources, access, published::add, Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void createRequiresManager() {
    service.create(ORG, CALLER, ORION);

    verify(access).require(ORG, CALLER, MemberRole.MANAGER);
    assertThat(published).extracting("action").containsExactly("resource.created");
  }

  @Test
  void listingActiveResourcesNeedsOnlyMember() {
    service.list(ORG, CALLER, ResourceFilter.none(), Pageable.unpaged());

    verify(access).require(ORG, CALLER, MemberRole.MEMBER);
  }

  @Test
  void listingArchivedResourcesNeedsManager() {
    var filter = new ResourceFilter(null, null, null, null, ResourceStatus.ARCHIVED);

    service.list(ORG, CALLER, filter, Pageable.unpaged());

    verify(access).require(ORG, CALLER, MemberRole.MANAGER);
  }

  @Test
  void staleVersionIsRejectedBeforeAnyChange() {
    BookableResource resource = BookableResource.create(ORG, ORION, NOW);
    when(resources.findByIdAndOrganizationId(resource.getId(), ORG))
        .thenReturn(Optional.of(resource));

    assertThatThrownBy(() -> service.update(ORG, CALLER, resource.getId(), Optional.of(7L), ORION))
        .isInstanceOf(PreconditionFailedException.class);
    verify(resources, never()).saveAndFlush(any());
  }

  @Test
  void duplicateActiveNameIsConflict() {
    when(resources.existsActiveName(eq(ORG), eq("Orion"), any())).thenReturn(true);

    assertThatThrownBy(() -> service.create(ORG, CALLER, ORION))
        .isInstanceOf(ResourceNameTakenException.class);
  }

  @Test
  void onlyTheNameConstraintIsMappedToConflict() {
    when(resources.saveAndFlush(any()))
        .thenThrow(
            new DataIntegrityViolationException(
                "x", new SQLException("violates uk_bookable_resource_active_name")))
        .thenThrow(
            new DataIntegrityViolationException(
                "x", new SQLException("violates ck_bookable_resource_capacity")));

    assertThatThrownBy(() -> service.create(ORG, CALLER, ORION))
        .isInstanceOf(ResourceNameTakenException.class);
    assertThatThrownBy(() -> service.create(ORG, CALLER, ORION))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void unknownResourceIsNotFound() {
    assertThatThrownBy(() -> service.get(ORG, CALLER, UUID.randomUUID()))
        .isInstanceOf(ResourceNotFoundException.class);
  }

  @Test
  void archiveIsIdempotent() {
    BookableResource resource = BookableResource.create(ORG, ORION, NOW);
    resource.archive(NOW.minusSeconds(60));
    when(resources.findByIdAndOrganizationId(resource.getId(), ORG))
        .thenReturn(Optional.of(resource));

    service.archive(ORG, CALLER, resource.getId());

    assertThat(resource.getArchivedAt()).isEqualTo(NOW.minusSeconds(60));
    assertThat(published).as("re-archiving changes nothing, so nothing is audited").isEmpty();
  }
}

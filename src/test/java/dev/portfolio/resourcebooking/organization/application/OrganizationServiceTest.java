package dev.portfolio.resourcebooking.organization.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.portfolio.resourcebooking.organization.domain.MemberRole;
import dev.portfolio.resourcebooking.organization.domain.Membership;
import dev.portfolio.resourcebooking.organization.domain.MembershipRepository;
import dev.portfolio.resourcebooking.organization.domain.Organization;
import dev.portfolio.resourcebooking.organization.domain.OrganizationRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;

class OrganizationServiceTest {

  private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");

  private final OrganizationRepository organizations = mock(OrganizationRepository.class);
  private final MembershipRepository memberships = mock(MembershipRepository.class);
  private final List<Object> published = new ArrayList<>();
  private final OrganizationService service =
      new OrganizationService(
          organizations,
          memberships,
          new OrganizationAccess(memberships),
          published::add,
          Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void creatorBecomesTheFirstAdmin() {
    UUID creator = UUID.randomUUID();

    Organization organization = service.create(creator, "Acme", "ACME");

    ArgumentCaptor<Membership> granted = ArgumentCaptor.forClass(Membership.class);
    verify(memberships).save(granted.capture());
    assertThat(granted.getValue().getUserId()).isEqualTo(creator);
    assertThat(granted.getValue().getOrganizationId()).isEqualTo(organization.getId());
    assertThat(granted.getValue().getRole()).isEqualTo(MemberRole.ADMIN);
    assertThat(published).extracting("action").containsExactly("organization.created");
  }

  @Test
  void takenSlugIsRejectedBeforeInsert() {
    when(organizations.existsBySlug("acme")).thenReturn(true);

    assertThatThrownBy(() -> service.create(UUID.randomUUID(), "Acme", "Acme"))
        .isInstanceOf(SlugAlreadyTakenException.class);
    verify(organizations, never()).saveAndFlush(any());
  }

  @Test
  void concurrentDuplicateSlugIsMappedToConflict() {
    when(organizations.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("dup"));

    assertThatThrownBy(() -> service.create(UUID.randomUUID(), "Acme", "acme"))
        .isInstanceOf(SlugAlreadyTakenException.class);
    verify(memberships, never()).save(any());
  }
}

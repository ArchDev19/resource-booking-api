package dev.portfolio.resourcebooking.organization.application;

import static dev.portfolio.resourcebooking.organization.domain.MemberRole.ADMIN;
import static dev.portfolio.resourcebooking.organization.domain.MemberRole.MANAGER;
import static dev.portfolio.resourcebooking.organization.domain.MemberRole.MEMBER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.portfolio.resourcebooking.identity.application.UserDirectory;
import dev.portfolio.resourcebooking.identity.application.UserSummary;
import dev.portfolio.resourcebooking.organization.domain.MemberRole;
import dev.portfolio.resourcebooking.organization.domain.Membership;
import dev.portfolio.resourcebooking.organization.domain.MembershipRepository;
import dev.portfolio.resourcebooking.organization.domain.Organization;
import dev.portfolio.resourcebooking.organization.domain.OrganizationRepository;
import dev.portfolio.resourcebooking.shared.audit.AuditEvent;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.dao.DataIntegrityViolationException;

/** Authorization and last-admin rules, without Spring or a database. */
class MembershipServiceTest {

  private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");
  private static final UUID ORG = UUID.randomUUID();
  private static final UUID CALLER = UUID.randomUUID();
  private static final UUID TARGET = UUID.randomUUID();

  private final MembershipRepository memberships = mock(MembershipRepository.class);
  private final OrganizationRepository organizations = mock(OrganizationRepository.class);
  private final UserDirectory userDirectory = mock(UserDirectory.class);
  private final List<Object> published = new ArrayList<>();
  private MembershipService service;

  @BeforeEach
  void setUp() {
    service =
        new MembershipService(
            memberships,
            organizations,
            new OrganizationAccess(memberships),
            userDirectory,
            published::add,
            Clock.fixed(NOW, ZoneOffset.UTC));
    when(organizations.findByIdForUpdate(ORG))
        .thenReturn(Optional.of(Organization.create("Acme", "acme", NOW)));
    when(userDirectory.findAllById(any()))
        .thenReturn(Map.of(TARGET, new UserSummary(TARGET, "t@example.test", "Target")));
  }

  private Membership given(UUID userId, MemberRole role) {
    Membership membership = Membership.grant(ORG, userId, role, NOW);
    when(memberships.findByOrganizationIdAndUserId(ORG, userId))
        .thenReturn(Optional.of(membership));
    return membership;
  }

  private void adminCount(long count) {
    when(memberships.countByOrganizationIdAndRole(ORG, ADMIN)).thenReturn(count);
  }

  @Test
  void nonMemberGetsNotFoundSoOrganizationExistenceIsNotRevealed() {
    assertThatThrownBy(() -> service.changeRole(ORG, CALLER, TARGET, MEMBER))
        .isInstanceOf(OrganizationNotFoundException.class);
  }

  @Test
  void unknownOrganizationGetsNotFound() {
    when(organizations.findByIdForUpdate(ORG)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.remove(ORG, CALLER, TARGET))
        .isInstanceOf(OrganizationNotFoundException.class);
  }

  @Test
  void managerCannotChangeRoles() {
    given(CALLER, MANAGER);
    given(TARGET, MEMBER);

    assertThatThrownBy(() -> service.changeRole(ORG, CALLER, TARGET, MANAGER))
        .isInstanceOf(InsufficientRoleException.class)
        .hasMessageContaining("ADMIN");
  }

  @Test
  void adminPromotesMember() {
    given(CALLER, ADMIN);
    Membership target = given(TARGET, MEMBER);

    Member result = service.changeRole(ORG, CALLER, TARGET, MANAGER);

    assertThat(target.getRole()).isEqualTo(MANAGER);
    assertThat(result.role()).isEqualTo(MANAGER);
    assertThat(result.email()).isEqualTo("t@example.test");
    assertThat(published)
        .singleElement()
        .isEqualTo(
            AuditEvent.of(ORG, CALLER, "member.role-changed", "member", TARGET)
                .with("from", MEMBER)
                .with("to", MANAGER));
  }

  @Test
  void lockIsTakenBeforeAnyMembershipIsRead() {
    given(CALLER, ADMIN);
    given(TARGET, MEMBER);

    service.changeRole(ORG, CALLER, TARGET, MANAGER);

    InOrder order = inOrder(organizations, memberships);
    order.verify(organizations).findByIdForUpdate(ORG);
    order.verify(memberships).findByOrganizationIdAndUserId(ORG, CALLER);
  }

  @Test
  void lastAdminCannotDemoteThemselves() {
    Membership self = given(CALLER, ADMIN);
    adminCount(1);

    assertThatThrownBy(() -> service.changeRole(ORG, CALLER, CALLER, MEMBER))
        .isInstanceOf(LastAdminException.class);
    assertThat(self.getRole()).isEqualTo(ADMIN);
  }

  @Test
  void adminCanBeDemotedWhenAnotherAdminExists() {
    given(CALLER, ADMIN);
    Membership target = given(TARGET, ADMIN);
    adminCount(2);

    service.changeRole(ORG, CALLER, TARGET, MEMBER);

    assertThat(target.getRole()).isEqualTo(MEMBER);
  }

  @Test
  void lastAdminCannotLeave() {
    given(CALLER, ADMIN);
    adminCount(1);

    assertThatThrownBy(() -> service.remove(ORG, CALLER, CALLER))
        .isInstanceOf(LastAdminException.class);
    verify(memberships, never()).delete(any());
    assertThat(published).isEmpty();
  }

  @Test
  void memberCanLeave() {
    Membership self = given(CALLER, MEMBER);

    service.remove(ORG, CALLER, CALLER);

    verify(memberships).delete(self);
    assertThat(published).extracting("action").containsExactly("member.left");
  }

  @Test
  void memberCannotRemoveSomeoneElse() {
    given(CALLER, MEMBER);
    given(TARGET, MEMBER);

    assertThatThrownBy(() -> service.remove(ORG, CALLER, TARGET))
        .isInstanceOf(InsufficientRoleException.class);
    verify(memberships, never()).delete(any());
  }

  @Test
  void removingSomeoneWhoIsNotAMemberIsNotFound() {
    given(CALLER, ADMIN);

    assertThatThrownBy(() -> service.remove(ORG, CALLER, TARGET))
        .isInstanceOf(MemberNotFoundException.class);
  }

  @Test
  void addRejectsUnknownEmail() {
    given(CALLER, ADMIN);
    when(userDirectory.findByEmail("nobody@example.test")).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.add(ORG, CALLER, "nobody@example.test", MEMBER))
        .isInstanceOf(UnknownUserException.class);
  }

  @Test
  void addRejectsExistingMember() {
    given(CALLER, ADMIN);
    given(TARGET, MEMBER);
    when(userDirectory.findByEmail("t@example.test"))
        .thenReturn(Optional.of(new UserSummary(TARGET, "t@example.test", "Target")));

    assertThatThrownBy(() -> service.add(ORG, CALLER, "t@example.test", MEMBER))
        .isInstanceOf(AlreadyMemberException.class);
  }

  @Test
  void addMapsConcurrentDuplicateInsertToConflict() {
    given(CALLER, ADMIN);
    when(userDirectory.findByEmail("t@example.test"))
        .thenReturn(Optional.of(new UserSummary(TARGET, "t@example.test", "Target")));
    when(memberships.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("dup"));

    assertThatThrownBy(() -> service.add(ORG, CALLER, "t@example.test", MEMBER))
        .isInstanceOf(AlreadyMemberException.class);
  }
}

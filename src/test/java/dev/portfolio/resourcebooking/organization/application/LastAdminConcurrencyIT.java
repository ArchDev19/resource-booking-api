package dev.portfolio.resourcebooking.organization.application;

import static org.assertj.core.api.Assertions.assertThat;

import dev.portfolio.resourcebooking.IntegrationTest;
import dev.portfolio.resourcebooking.identity.application.AuthService;
import dev.portfolio.resourcebooking.organization.domain.MemberRole;
import dev.portfolio.resourcebooking.organization.domain.MembershipRepository;
import dev.portfolio.resourcebooking.support.AuthTestSupport;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Write-skew race on the "at least one admin" invariant. Without the organization row lock, both
 * transactions count two admins, both proceed, and the organization ends up with none.
 */
@IntegrationTest
class LastAdminConcurrencyIT {

  @Autowired AuthService authService;
  @Autowired OrganizationService organizationService;
  @Autowired MembershipService membershipService;
  @Autowired MembershipRepository memberships;

  private record Admin(UUID id, String email) {}

  private Admin newAdminCandidate() {
    String email = AuthTestSupport.uniqueEmail();
    return new Admin(authService.register(email, AuthTestSupport.PASSWORD, "Admin").getId(), email);
  }

  /** An organization with exactly two admins. */
  private UUID organizationWithAdmins(Admin first, Admin second) {
    String slug = "race-" + UUID.randomUUID().toString().substring(0, 8);
    UUID orgId = organizationService.create(first.id(), "Race", slug).getId();
    membershipService.add(orgId, first.id(), second.email(), MemberRole.ADMIN);
    return orgId;
  }

  @RepeatedTest(5)
  void twoAdminsLeavingAtTheSameTimeLeaveExactlyOneAdmin() throws Exception {
    Admin a = newAdminCandidate();
    Admin b = newAdminCandidate();
    UUID orgId = organizationWithAdmins(a, b);
    UUID first = a.id();
    UUID second = b.id();

    List<Throwable> failures =
        runConcurrently(
            () -> {
              membershipService.remove(orgId, first, first);
              return null;
            },
            () -> {
              membershipService.remove(orgId, second, second);
              return null;
            });

    assertThat(failures).hasSize(1);
    assertThat(failures.getFirst()).isInstanceOf(LastAdminException.class);
    assertThat(memberships.countByOrganizationIdAndRole(orgId, MemberRole.ADMIN)).isEqualTo(1);
  }

  @RepeatedTest(5)
  void twoAdminsDemotingEachOtherAtTheSameTimeLeaveExactlyOneAdmin() throws Exception {
    Admin a = newAdminCandidate();
    Admin b = newAdminCandidate();
    UUID orgId = organizationWithAdmins(a, b);
    UUID first = a.id();
    UUID second = b.id();

    List<Throwable> failures =
        runConcurrently(
            () -> membershipService.changeRole(orgId, first, second, MemberRole.MEMBER),
            () -> membershipService.changeRole(orgId, second, first, MemberRole.MEMBER));

    // The loser was demoted by the winner before it got the lock, so it is no longer an ADMIN.
    assertThat(failures).hasSize(1);
    assertThat(failures.getFirst()).isInstanceOf(InsufficientRoleException.class);
    assertThat(memberships.countByOrganizationIdAndRole(orgId, MemberRole.ADMIN)).isEqualTo(1);
  }

  private static List<Throwable> runConcurrently(Callable<?>... tasks) throws Exception {
    CountDownLatch start = new CountDownLatch(1);
    List<Throwable> failures = new ArrayList<>();
    try (ExecutorService pool = Executors.newFixedThreadPool(tasks.length)) {
      List<Future<?>> futures = new ArrayList<>();
      for (Callable<?> task : tasks) {
        futures.add(
            pool.submit(() -> {
              start.await();
              return task.call();
            }));
      }
      start.countDown();
      for (Future<?> future : futures) {
        try {
          future.get();
        } catch (ExecutionException ex) {
          failures.add(ex.getCause());
        }
      }
    }
    return failures;
  }
}

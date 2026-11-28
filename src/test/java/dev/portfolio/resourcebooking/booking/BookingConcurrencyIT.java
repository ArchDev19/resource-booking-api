package dev.portfolio.resourcebooking.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.portfolio.resourcebooking.IntegrationTest;
import dev.portfolio.resourcebooking.booking.application.BookingRepository;
import dev.portfolio.resourcebooking.booking.application.BookingService;
import dev.portfolio.resourcebooking.booking.domain.Booking;
import dev.portfolio.resourcebooking.booking.domain.BookingRuleViolationException;
import dev.portfolio.resourcebooking.booking.domain.SlotUnavailableException;
import dev.portfolio.resourcebooking.booking.domain.TimeSlot;
import dev.portfolio.resourcebooking.identity.application.AuthService;
import dev.portfolio.resourcebooking.organization.application.MembershipService;
import dev.portfolio.resourcebooking.organization.application.OrganizationService;
import dev.portfolio.resourcebooking.organization.domain.MemberRole;
import dev.portfolio.resourcebooking.resource.application.ResourceService;
import dev.portfolio.resourcebooking.resource.domain.ResourceDetails;
import dev.portfolio.resourcebooking.resource.domain.ResourceType;
import dev.portfolio.resourcebooking.support.AuthTestSupport;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The race the whole project is built around: many people book the same slot at the same instant.
 * There is no application-level lock; correctness comes only from the exclusion constraint.
 */
@IntegrationTest
class BookingConcurrencyIT {

  private static final int THREADS = 12;
  private static final Instant DAY =
      Instant.now().truncatedTo(ChronoUnit.DAYS).plus(2, ChronoUnit.DAYS);

  @Autowired AuthService authService;
  @Autowired OrganizationService organizationService;
  @Autowired MembershipService membershipService;
  @Autowired ResourceService resourceService;
  @Autowired BookingService bookingService;
  @Autowired JdbcTemplate jdbc;
  @Autowired BookingRepository bookingRepository;
  @Autowired TransactionTemplate transactions;

  UUID orgId;
  UUID manager;
  UUID resourceId;
  List<UUID> members;

  @BeforeEach
  void setUp() {
    manager = newUser();
    orgId =
        organizationService
            .create(manager, "Race", "race-" + UUID.randomUUID().toString().substring(0, 8))
            .getId();
    resourceId =
        resourceService
            .create(
                orgId,
                manager,
                new ResourceDetails(
                    "Hot desk " + UUID.randomUUID(), ResourceType.ROOM, null, null, 1, true))
            .getId();
    members = new ArrayList<>();
    for (int i = 0; i < THREADS; i++) {
      UUID member = newUser();
      membershipService.add(orgId, manager, emailOf(member), MemberRole.MEMBER);
      members.add(member);
    }
  }

  private final java.util.Map<UUID, String> emails = new java.util.HashMap<>();

  private UUID newUser() {
    String email = AuthTestSupport.uniqueEmail();
    UUID id = authService.register(email, AuthTestSupport.PASSWORD, "Racer").getId();
    emails.put(id, email);
    return id;
  }

  private String emailOf(UUID userId) {
    return emails.get(userId);
  }

  private static TimeSlot slot(int startHour, int startMinute, int endHour, int endMinute) {
    return new TimeSlot(
        DAY.plus(startHour, ChronoUnit.HOURS).plus(startMinute, ChronoUnit.MINUTES),
        DAY.plus(endHour, ChronoUnit.HOURS).plus(endMinute, ChronoUnit.MINUTES));
  }

  @RepeatedTest(3)
  void manyMembersRacingForOverlappingSlotsYieldExactlyOneBooking() throws Exception {
    List<Callable<Booking>> tasks = new ArrayList<>();
    for (int i = 0; i < THREADS; i++) {
      UUID member = members.get(i);
      // Different but mutually overlapping slots: all contain 10:00-10:05.
      TimeSlot slot = slot(9, 55 + (i % 5), 10, 5 + i);
      tasks.add(() -> bookingService.create(orgId, member, resourceId, slot, null));
    }

    List<Object> outcomes = runConcurrently(tasks);

    assertThat(outcomes).filteredOn(Booking.class::isInstance).hasSize(1);
    assertThat(outcomes)
        .filteredOn(SlotUnavailableException.class::isInstance)
        .hasSize(THREADS - 1);
    Integer active =
        jdbc.queryForObject(
            "SELECT count(*) FROM booking WHERE resource_id = ? AND status IN ('PENDING','CONFIRMED')",
            Integer.class,
            resourceId);
    assertThat(active).isEqualTo(1);
  }

  /**
   * Approve and reject both require PENDING, so whatever the interleaving only one may succeed. (A
   * race of approve against cancel would be a bad test: run one after the other, both are legal.)
   */
  @RepeatedTest(3)
  void approveAndRejectRacingOnTheSameBookingLetExactlyOneWin() throws Exception {
    Booking pending =
        bookingService.create(orgId, members.getFirst(), resourceId, slot(14, 0, 15, 0), null);

    List<Object> outcomes =
        runConcurrently(
            List.of(
                () -> bookingService.approve(orgId, manager, pending.id()),
                () -> bookingService.reject(orgId, manager, pending.id(), "No")));

    // The loser either collides on the version column (both read PENDING), or it read the
    // winner's committed state and the state machine refuses it.
    assertThat(outcomes).filteredOn(Booking.class::isInstance).hasSize(1);
    assertThat(outcomes)
        .filteredOn(o ->
            o instanceof OptimisticLockingFailureException
                || o instanceof BookingRuleViolationException)
        .hasSize(1);
  }

  /**
   * Forces the interleaving that the random race only sometimes hits: transaction A reads the
   * booking, B approves and commits, then A writes its stale copy. The version check must refuse
   * A's write instead of silently overwriting B's decision (lost update).
   */
  @org.junit.jupiter.api.Test
  void staleWriteIsRejectedByOptimisticLocking() {
    Booking pending =
        bookingService.create(orgId, members.getFirst(), resourceId, slot(16, 0, 17, 0), null);

    assertThatThrownBy(() ->
            transactions.executeWithoutResult(status -> {
              Booking stale = bookingRepository.find(orgId, pending.id()).orElseThrow();
              runInOtherTransaction(() -> bookingService.approve(orgId, manager, pending.id()));
              stale.reject(manager, "Too late", Instant.now());
              bookingRepository.update(stale);
            }))
        .isInstanceOf(OptimisticLockingFailureException.class);

    assertThat(bookingService.get(orgId, manager, pending.id()).status())
        .isEqualTo(dev.portfolio.resourcebooking.booking.domain.BookingStatus.CONFIRMED);
  }

  /** Runs on another thread, hence in its own transaction, and waits for it to commit. */
  private static void runInOtherTransaction(Runnable action) {
    try (ExecutorService other = Executors.newSingleThreadExecutor()) {
      other.submit(action).get();
    } catch (Exception ex) {
      throw new IllegalStateException(ex);
    }
  }

  /** Runs all tasks at once; returns each result or the exception it threw. */
  private static <T> List<Object> runConcurrently(List<Callable<T>> tasks) throws Exception {
    CountDownLatch start = new CountDownLatch(1);
    List<Object> outcomes = new ArrayList<>();
    try (ExecutorService pool = Executors.newFixedThreadPool(tasks.size())) {
      List<Future<T>> futures = new ArrayList<>();
      for (Callable<T> task : tasks) {
        futures.add(
            pool.submit(() -> {
              start.await();
              return task.call();
            }));
      }
      start.countDown();
      for (Future<T> future : futures) {
        try {
          outcomes.add(future.get());
        } catch (ExecutionException ex) {
          outcomes.add(ex.getCause());
        }
      }
    }
    return outcomes;
  }
}

package dev.portfolio.resourcebooking.booking.domain;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Aggregate root of the booking module. Plain Java: no Spring, no JPA (ADR-0001). All lifecycle
 * rules live here and are unit-tested without a container.
 *
 * <p>Two invariants are deliberately <b>not</b> enforced here:
 *
 * <ul>
 *   <li><b>No overlaps</b>: checking it needs every other booking, and an in-memory check races
 *       under concurrency. The database exclusion constraint enforces it atomically (ADR-0006).
 *   <li><b>Who may act</b> (owner or MANAGER): that is authorization, done by the application
 *       layer. This class receives the facts it needs ({@code actorIsManager}).
 * </ul>
 */
public final class Booking {

  private final UUID id;
  private final UUID organizationId;
  private final UUID resourceId;
  private final UUID bookedBy;
  private final TimeSlot slot;
  private final String purpose;
  private final Instant createdAt;
  private BookingStatus status;
  private UUID decidedBy;
  private Instant decidedAt;
  private String decisionNote;
  private UUID cancelledBy;
  private Instant cancelledAt;
  private Instant updatedAt;

  private Booking(Snapshot s) {
    this.id = Objects.requireNonNull(s.id());
    this.organizationId = Objects.requireNonNull(s.organizationId());
    this.resourceId = Objects.requireNonNull(s.resourceId());
    this.bookedBy = Objects.requireNonNull(s.bookedBy());
    this.slot = Objects.requireNonNull(s.slot());
    this.purpose = s.purpose();
    this.status = Objects.requireNonNull(s.status());
    this.decidedBy = s.decidedBy();
    this.decidedAt = s.decidedAt();
    this.decisionNote = s.decisionNote();
    this.cancelledBy = s.cancelledBy();
    this.cancelledAt = s.cancelledAt();
    this.createdAt = Objects.requireNonNull(s.createdAt());
    this.updatedAt = Objects.requireNonNull(s.updatedAt());
  }

  /**
   * Creates a booking after checking the policy. It starts CONFIRMED, or PENDING if it needs a
   * manager's approval.
   */
  public static Booking request(
      UUID organizationId,
      UUID resourceId,
      UUID requester,
      TimeSlot slot,
      String purpose,
      BookingRules rules,
      boolean needsApproval,
      Instant now) {
    rules.checkNewBooking(slot, now);
    Instant at = micros(now);
    return new Booking(
        new Snapshot(
            UUID.randomUUID(),
            organizationId,
            resourceId,
            requester,
            slot,
            purpose == null || purpose.isBlank() ? null : purpose.strip(),
            needsApproval ? BookingStatus.PENDING : BookingStatus.CONFIRMED,
            null,
            null,
            null,
            null,
            null,
            at,
            at));
  }

  /** Rebuilds a booking from storage; no rule is re-checked. */
  public static Booking restore(Snapshot snapshot) {
    return new Booking(snapshot);
  }

  public void approve(UUID manager, Instant now) {
    requireStatus(BookingStatus.PENDING, "approved");
    if (slot.hasStartedAt(now)) {
      throw new BookingRuleViolationException(
          "booking-already-started", "A booking that has already started cannot be approved");
    }
    decide(BookingStatus.CONFIRMED, manager, null, now);
  }

  public void reject(UUID manager, String note, Instant now) {
    requireStatus(BookingStatus.PENDING, "rejected");
    decide(BookingStatus.REJECTED, manager, note, now);
  }

  /**
   * Cancels the booking and frees the slot.
   *
   * <ul>
   *   <li>Nobody can cancel a booking that has ended.
   *   <li>A MANAGER can cancel any time before the end (e.g. the room is needed for maintenance).
   *   <li>The owner can withdraw a PENDING request any time before the start. A CONFIRMED booking
   *       must be cancelled at least {@code cancellationNotice} before its start.
   * </ul>
   */
  public void cancel(UUID actor, boolean actorIsManager, BookingRules rules, Instant now) {
    if (!status.holdsSlot()) {
      throw invalidTransition("cancelled");
    }
    if (slot.hasEndedAt(now)) {
      throw new BookingRuleViolationException(
          "booking-already-ended", "A booking that has ended cannot be cancelled");
    }
    if (!actorIsManager) {
      if (slot.hasStartedAt(now)) {
        throw new BookingRuleViolationException(
            "booking-already-started",
            "A booking that has started can only be cancelled by a manager");
      }
      Instant deadline = slot.start().minus(rules.cancellationNotice());
      if (status == BookingStatus.CONFIRMED && now.isAfter(deadline)) {
        throw new BookingRuleViolationException(
            "cancellation-window-closed",
            "Bookings must be cancelled at least %d minutes before they start; ask a manager"
                .formatted(rules.cancellationNotice().toMinutes()));
      }
    }
    this.status = BookingStatus.CANCELLED;
    this.cancelledBy = Objects.requireNonNull(actor, "actor");
    this.cancelledAt = micros(now);
    this.updatedAt = this.cancelledAt;
  }

  public boolean isOwnedBy(UUID userId) {
    return bookedBy.equals(userId);
  }

  private void decide(BookingStatus outcome, UUID manager, String note, Instant now) {
    this.status = outcome;
    this.decidedBy = Objects.requireNonNull(manager, "manager");
    this.decidedAt = micros(now);
    this.decisionNote = note == null || note.isBlank() ? null : note.strip();
    this.updatedAt = this.decidedAt;
  }

  private void requireStatus(BookingStatus expected, String action) {
    if (status != expected) {
      throw invalidTransition(action);
    }
  }

  private BookingRuleViolationException invalidTransition(String action) {
    return new BookingRuleViolationException(
        "invalid-status-transition",
        "A %s booking cannot be %s".formatted(status.name().toLowerCase(Locale.ROOT), action));
  }

  /** PostgreSQL stores microseconds; truncating keeps returned and stored values identical. */
  private static Instant micros(Instant instant) {
    return instant.truncatedTo(ChronoUnit.MICROS);
  }

  public Snapshot snapshot() {
    return new Snapshot(
        id,
        organizationId,
        resourceId,
        bookedBy,
        slot,
        purpose,
        status,
        decidedBy,
        decidedAt,
        decisionNote,
        cancelledBy,
        cancelledAt,
        createdAt,
        updatedAt);
  }

  public UUID id() {
    return id;
  }

  public UUID organizationId() {
    return organizationId;
  }

  public UUID resourceId() {
    return resourceId;
  }

  public UUID bookedBy() {
    return bookedBy;
  }

  public TimeSlot slot() {
    return slot;
  }

  public BookingStatus status() {
    return status;
  }

  /**
   * Full state, used to persist and to restore a booking, and to read it in adapters. Keeping it as
   * one record means a new field cannot be forgotten in one of the mappings without a compile
   * error.
   */
  public record Snapshot(
      UUID id,
      UUID organizationId,
      UUID resourceId,
      UUID bookedBy,
      TimeSlot slot,
      String purpose,
      BookingStatus status,
      UUID decidedBy,
      Instant decidedAt,
      String decisionNote,
      UUID cancelledBy,
      Instant cancelledAt,
      Instant createdAt,
      Instant updatedAt) {}
}

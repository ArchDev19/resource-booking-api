package dev.portfolio.resourcebooking.booking.infrastructure.persistence;

import dev.portfolio.resourcebooking.booking.domain.Booking;
import dev.portfolio.resourcebooking.booking.domain.BookingStatus;
import dev.portfolio.resourcebooking.booking.domain.TimeSlot;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

/**
 * JPA mapping of {@link Booking}. It lives in the adapter, so the domain class stays free of
 * persistence annotations. The cost is the two mapping methods below (ADR-0001).
 */
@Entity
@Table(name = "booking")
class BookingEntity {

  @Id private UUID id;

  @Column(name = "organization_id", nullable = false, updatable = false)
  private UUID organizationId;

  @Column(name = "resource_id", nullable = false, updatable = false)
  private UUID resourceId;

  @Column(name = "booked_by", nullable = false, updatable = false)
  private UUID bookedBy;

  @Column(name = "starts_at", nullable = false, updatable = false)
  private Instant startsAt;

  @Column(name = "ends_at", nullable = false, updatable = false)
  private Instant endsAt;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private BookingStatus status;

  @Column(length = 200, updatable = false)
  private String purpose;

  @Column(name = "decided_by")
  private UUID decidedBy;

  @Column(name = "decided_at")
  private Instant decidedAt;

  @Column(name = "decision_note", length = 500)
  private String decisionNote;

  @Column(name = "cancelled_by")
  private UUID cancelledBy;

  @Column(name = "cancelled_at")
  private Instant cancelledAt;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  @Version private Long version;

  protected BookingEntity() {
    // for JPA
  }

  static BookingEntity from(Booking booking) {
    Booking.Snapshot s = booking.snapshot();
    BookingEntity entity = new BookingEntity();
    entity.id = s.id();
    entity.organizationId = s.organizationId();
    entity.resourceId = s.resourceId();
    entity.bookedBy = s.bookedBy();
    entity.startsAt = s.slot().start();
    entity.endsAt = s.slot().end();
    entity.purpose = s.purpose();
    entity.createdAt = s.createdAt();
    entity.copyMutableState(s);
    return entity;
  }

  /** Only the fields a lifecycle transition can change; the rest is immutable. */
  void copyMutableState(Booking.Snapshot s) {
    this.status = s.status();
    this.decidedBy = s.decidedBy();
    this.decidedAt = s.decidedAt();
    this.decisionNote = s.decisionNote();
    this.cancelledBy = s.cancelledBy();
    this.cancelledAt = s.cancelledAt();
    this.updatedAt = s.updatedAt();
  }

  Booking toDomain() {
    return Booking.restore(
        new Booking.Snapshot(
            id,
            organizationId,
            resourceId,
            bookedBy,
            new TimeSlot(startsAt, endsAt),
            purpose,
            status,
            decidedBy,
            decidedAt,
            decisionNote,
            cancelledBy,
            cancelledAt,
            createdAt,
            updatedAt));
  }

  UUID getId() {
    return id;
  }
}

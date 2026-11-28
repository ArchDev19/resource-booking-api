package dev.portfolio.resourcebooking.resource.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * Something members of an organization can book. Named {@code BookableResource} to avoid a clash
 * with Spring's {@code Resource}.
 *
 * <p>Resources are <b>archived, never deleted</b>: bookings (phase 5) keep a reference to them, and
 * the history must stay readable. An archived resource cannot be edited or booked.
 */
@Entity
@Table(name = "bookable_resource")
public class BookableResource {

  @Id private UUID id;

  @Column(name = "organization_id", nullable = false, updatable = false)
  private UUID organizationId;

  @Column(nullable = false, length = 100)
  private String name;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private ResourceType type;

  @Column(length = 500)
  private String description;

  @Column(length = 200)
  private String location;

  private Integer capacity;

  @Column(name = "requires_approval", nullable = false)
  private boolean requiresApproval;

  @Column(name = "archived_at")
  private Instant archivedAt;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  @Version private Long version;

  protected BookableResource() {
    // for JPA
  }

  private BookableResource(UUID organizationId, ResourceDetails details, Instant now) {
    this.id = UUID.randomUUID();
    this.organizationId = Objects.requireNonNull(organizationId, "organizationId");
    this.createdAt = micros(now);
    apply(details, now);
  }

  public static BookableResource create(UUID organizationId, ResourceDetails details, Instant now) {
    return new BookableResource(organizationId, details, Objects.requireNonNull(now, "now"));
  }

  public void update(ResourceDetails details, Instant now) {
    if (isArchived()) {
      throw new ResourceArchivedException();
    }
    apply(details, now);
  }

  /** Idempotent: archiving an archived resource keeps the original archive time. */
  public void archive(Instant now) {
    if (!isArchived()) {
      this.archivedAt = micros(now);
      this.updatedAt = this.archivedAt;
    }
  }

  public boolean isArchived() {
    return archivedAt != null;
  }

  private void apply(ResourceDetails details, Instant now) {
    Objects.requireNonNull(details, "details");
    this.name = details.name();
    this.type = details.type();
    this.description = details.description();
    this.location = details.location();
    this.capacity = details.capacity();
    this.requiresApproval = details.requiresApproval();
    this.updatedAt = micros(now);
  }

  private static Instant micros(Instant instant) {
    return instant.truncatedTo(ChronoUnit.MICROS);
  }

  public UUID getId() {
    return id;
  }

  public UUID getOrganizationId() {
    return organizationId;
  }

  public String getName() {
    return name;
  }

  public ResourceType getType() {
    return type;
  }

  public String getDescription() {
    return description;
  }

  public String getLocation() {
    return location;
  }

  public Integer getCapacity() {
    return capacity;
  }

  public boolean isRequiresApproval() {
    return requiresApproval;
  }

  public Instant getArchivedAt() {
    return archivedAt;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getUpdatedAt() {
    return updatedAt;
  }

  /** Optimistic-lock version, exposed to clients as the ETag. {@code 0} right after creation. */
  public long getVersion() {
    return version == null ? 0 : version;
  }
}

package dev.portfolio.resourcebooking.organization.domain;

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
 * Grants a user a {@link MemberRole} in one organization.
 *
 * <p>Both references are plain id columns, not {@code @ManyToOne}. {@code userId} points into
 * another module (identity), which this module must not reach into (ADR-0001). It also keeps
 * authorization checks to one indexed single-row query.
 */
@Entity
@Table(name = "membership")
public class Membership {

  @Id private UUID id;

  @Column(name = "organization_id", nullable = false, updatable = false)
  private UUID organizationId;

  @Column(name = "user_id", nullable = false, updatable = false)
  private UUID userId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private MemberRole role;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Version private Long version;

  protected Membership() {
    // for JPA
  }

  private Membership(UUID organizationId, UUID userId, MemberRole role, Instant now) {
    this.id = UUID.randomUUID();
    this.organizationId = Objects.requireNonNull(organizationId, "organizationId");
    this.userId = Objects.requireNonNull(userId, "userId");
    this.role = Objects.requireNonNull(role, "role");
    this.createdAt = now.truncatedTo(ChronoUnit.MICROS);
  }

  public static Membership grant(UUID organizationId, UUID userId, MemberRole role, Instant now) {
    return new Membership(organizationId, userId, role, Objects.requireNonNull(now, "now"));
  }

  public void changeRole(MemberRole newRole) {
    this.role = Objects.requireNonNull(newRole, "newRole");
  }

  public boolean has(MemberRole required) {
    return role.includes(required);
  }

  public boolean isAdmin() {
    return role == MemberRole.ADMIN;
  }

  public UUID getId() {
    return id;
  }

  public UUID getOrganizationId() {
    return organizationId;
  }

  public UUID getUserId() {
    return userId;
  }

  public MemberRole getRole() {
    return role;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}

package dev.portfolio.resourcebooking.identity.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * A stored refresh token. Only its SHA-256 hash is persisted, never the raw value.
 *
 * <p>{@code userId} is a plain column, not a {@code @ManyToOne}. Token operations never need the
 * user entity, and loading it would cost an extra query.
 */
@Entity
@Table(name = "refresh_token")
public class RefreshToken {

  @Id private UUID id;

  @Column(name = "user_id", nullable = false, updatable = false)
  private UUID userId;

  @Column(name = "family_id", nullable = false, updatable = false)
  private UUID familyId;

  @Column(name = "token_hash", nullable = false, updatable = false, length = 64)
  private String tokenHash;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "expires_at", nullable = false, updatable = false)
  private Instant expiresAt;

  @Column(name = "revoked_at")
  private Instant revokedAt;

  protected RefreshToken() {
    // for JPA
  }

  private RefreshToken(UUID userId, UUID familyId, String tokenHash, Instant now, Duration ttl) {
    this.id = UUID.randomUUID();
    this.userId = userId;
    this.familyId = familyId;
    this.tokenHash = tokenHash;
    this.createdAt = now;
    this.expiresAt = now.plus(ttl);
  }

  public static RefreshToken issue(
      UUID userId, UUID familyId, String tokenHash, Instant now, Duration ttl) {
    return new RefreshToken(userId, familyId, tokenHash, now, ttl);
  }

  public boolean isRevoked() {
    return revokedAt != null;
  }

  public boolean isExpiredAt(Instant now) {
    return !now.isBefore(expiresAt);
  }

  public UUID getId() {
    return id;
  }

  public UUID getUserId() {
    return userId;
  }

  public UUID getFamilyId() {
    return familyId;
  }

  public Instant getExpiresAt() {
    return expiresAt;
  }
}

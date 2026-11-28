package dev.portfolio.resourcebooking.identity.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * A person who can sign in. Roles are not stored here: they are granted per organization through
 * memberships (phase 3), because the same user can be ADMIN in one organization and MEMBER in
 * another.
 *
 * <p>The only way to create one is {@link #register}, which guarantees a normalized email and an
 * application-assigned id, so there are no half-initialized instances. There are no setters: the
 * account has no mutable state yet (YAGNI).
 */
@Entity
@Table(name = "user_account")
public class UserAccount {

  @Id private UUID id;

  @Column(nullable = false, length = 254)
  private String email;

  @Column(name = "password_hash", nullable = false, length = 100)
  private String passwordHash;

  @Column(name = "display_name", nullable = false, length = 100)
  private String displayName;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Version private Long version;

  protected UserAccount() {
    // for JPA
  }

  private UserAccount(String email, String passwordHash, String displayName, Instant createdAt) {
    this.id = UUID.randomUUID();
    this.email = email;
    this.passwordHash = passwordHash;
    this.displayName = displayName;
    // PostgreSQL timestamptz has microsecond precision; truncate so the value returned on creation
    // is identical to the one read back later.
    this.createdAt = createdAt.truncatedTo(ChronoUnit.MICROS);
  }

  public static UserAccount register(
      String email, String passwordHash, String displayName, Instant now) {
    Objects.requireNonNull(passwordHash, "passwordHash");
    Objects.requireNonNull(now, "now");
    return new UserAccount(normalizeEmail(email), passwordHash, displayName.strip(), now);
  }

  /**
   * Emails are compared case-insensitively. Lower-casing the whole address is a pragmatic choice:
   * real providers treat the local part as case-insensitive, and it prevents duplicate accounts.
   */
  public static String normalizeEmail(String email) {
    return Objects.requireNonNull(email, "email").strip().toLowerCase(Locale.ROOT);
  }

  public UUID getId() {
    return id;
  }

  public String getEmail() {
    return email;
  }

  public String getPasswordHash() {
    return passwordHash;
  }

  public String getDisplayName() {
    return displayName;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}

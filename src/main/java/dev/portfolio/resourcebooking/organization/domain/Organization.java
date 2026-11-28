package dev.portfolio.resourcebooking.organization.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * A tenant. Resources and bookings belong to exactly one organization, and every user acts in it
 * through a {@link Membership}.
 *
 * <p>The {@code slug} is a unique, URL-friendly name such as {@code acme-labs}. It is validated
 * here and by a database {@code CHECK} constraint.
 */
@Entity
@Table(name = "organization")
public class Organization {

  /** 3–50 chars: lowercase letters, digits and inner hyphens. */
  public static final Pattern SLUG_FORMAT = Pattern.compile("^[a-z0-9][a-z0-9-]{1,48}[a-z0-9]$");

  @Id private UUID id;

  @Column(nullable = false, length = 100)
  private String name;

  @Column(nullable = false, length = 50, updatable = false)
  private String slug;

  @Embedded private BookingPolicy bookingPolicy;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Version private Long version;

  protected Organization() {
    // for JPA
  }

  private Organization(String name, String slug, Instant now) {
    this.id = UUID.randomUUID();
    this.name = name;
    this.slug = slug;
    this.bookingPolicy = BookingPolicy.DEFAULT;
    this.createdAt = now.truncatedTo(ChronoUnit.MICROS);
  }

  public static Organization create(String name, String slug, Instant now) {
    Objects.requireNonNull(now, "now");
    String normalizedSlug = normalizeSlug(slug);
    if (!SLUG_FORMAT.matcher(normalizedSlug).matches()) {
      throw new InvalidSlugException();
    }
    return new Organization(Objects.requireNonNull(name, "name").strip(), normalizedSlug, now);
  }

  public static String normalizeSlug(String slug) {
    return Objects.requireNonNull(slug, "slug").strip().toLowerCase(Locale.ROOT);
  }

  public void changeBookingPolicy(BookingPolicy newPolicy) {
    this.bookingPolicy = Objects.requireNonNull(newPolicy, "newPolicy");
  }

  public UUID getId() {
    return id;
  }

  public String getName() {
    return name;
  }

  public String getSlug() {
    return slug;
  }

  public BookingPolicy getBookingPolicy() {
    return bookingPolicy;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}

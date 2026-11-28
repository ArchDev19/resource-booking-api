package dev.portfolio.resourcebooking.organization.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class OrganizationTest {

  private static final Instant NOW = Instant.parse("2026-11-28T10:00:00.123456789Z");

  @Test
  void createNormalizesInputAndAppliesDefaultPolicy() {
    Organization organization = Organization.create("  Acme Labs ", " ACME-Labs ", NOW);

    assertThat(organization.getId()).isNotNull();
    assertThat(organization.getName()).isEqualTo("Acme Labs");
    assertThat(organization.getSlug()).isEqualTo("acme-labs");
    assertThat(organization.getBookingPolicy()).isEqualTo(BookingPolicy.DEFAULT);
    assertThat(organization.getCreatedAt()).isEqualTo("2026-11-28T10:00:00.123456Z");
  }

  @ParameterizedTest
  @ValueSource(strings = {"ab", "-acme", "acme-", "acme labs", "acme_labs", "ácme", ""})
  void rejectsInvalidSlugs(String slug) {
    assertThatThrownBy(() -> Organization.create("Acme", slug, NOW))
        .isInstanceOf(InvalidSlugException.class);
  }

  @Test
  void bookingPolicyCanBeReplaced() {
    Organization organization = Organization.create("Acme", "acme", NOW);
    BookingPolicy policy = new BookingPolicy(60, 30, 14, 120);

    organization.changeBookingPolicy(policy);

    assertThat(organization.getBookingPolicy()).isEqualTo(policy);
  }
}

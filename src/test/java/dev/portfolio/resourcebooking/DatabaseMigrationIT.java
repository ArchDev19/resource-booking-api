package dev.portfolio.resourcebooking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@IntegrationTest
class DatabaseMigrationIT {

  @Autowired private JdbcTemplate jdbcTemplate;

  @Test
  void allFlywayMigrationsSucceeded() {
    Integer failed =
        jdbcTemplate.queryForObject(
            "SELECT count(*) FROM flyway_schema_history WHERE NOT success", Integer.class);

    assertThat(failed).isZero();
  }

  @Test
  void btreeGistExtensionIsInstalled() {
    Integer installed =
        jdbcTemplate.queryForObject(
            "SELECT count(*) FROM pg_extension WHERE extname = 'btree_gist'", Integer.class);

    assertThat(installed).isEqualTo(1);
  }

  /** Defense in depth: the schema rejects data that bypasses the application's validation. */
  @Test
  void organizationConstraintsRejectInvalidData() {
    String insert =
        """
        INSERT INTO organization (id, name, slug, max_booking_minutes, min_notice_minutes,
                                  max_advance_days, cancellation_notice_minutes, created_at, version)
        VALUES (gen_random_uuid(), 'x', ?, ?, 0, 30, 0, now(), 0)
        """;

    assertThatThrownBy(() -> jdbcTemplate.update(insert, "Bad Slug", 60))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("ck_organization_slug_format");
    assertThatThrownBy(() -> jdbcTemplate.update(insert, "valid-slug", 5))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("ck_organization_max_booking");
  }
}

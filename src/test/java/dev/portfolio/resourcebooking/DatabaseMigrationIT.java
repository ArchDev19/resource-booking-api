package dev.portfolio.resourcebooking;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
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
}

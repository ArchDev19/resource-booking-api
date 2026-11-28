package dev.portfolio.resourcebooking.identity.application;

import static org.assertj.core.api.Assertions.assertThat;

import dev.portfolio.resourcebooking.IntegrationTest;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

@IntegrationTest
class RefreshTokenCleanupIT {

  @Autowired RefreshTokenCleanupJob job;
  @Autowired JdbcTemplate jdbc;

  private UUID insertToken(UUID user, Duration expiresFromNow, boolean revoked) {
    UUID id = UUID.randomUUID();
    Instant now = Instant.now();
    Instant expires = now.plus(expiresFromNow);
    jdbc.update(
        """
        INSERT INTO refresh_token (id, user_id, family_id, token_hash, created_at, expires_at,
                                   revoked_at)
        VALUES (?, ?, gen_random_uuid(), ?, ?, ?, ?)
        """,
        id,
        user,
        UUID.randomUUID().toString().replace("-", "") + "00000000000000000000000000000000",
        Timestamp.from(expires.minus(Duration.ofDays(7))),
        Timestamp.from(expires),
        revoked ? Timestamp.from(now) : null);
    return id;
  }

  @Test
  void deletesOnlyTokensExpiredBeyondTheGracePeriod() {
    UUID user = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO user_account VALUES (?, ?, 'x', 'Cleanup', now(), 0)",
        user,
        "cleanup-" + user + "@example.test");
    UUID longExpired = insertToken(user, Duration.ofDays(-3), false);
    UUID justExpired = insertToken(user, Duration.ofHours(-1), false);
    UUID revokedButValid = insertToken(user, Duration.ofDays(3), true);
    UUID active = insertToken(user, Duration.ofDays(3), false);

    job.purgeExpired();

    List<UUID> remaining =
        jdbc.queryForList("SELECT id FROM refresh_token WHERE user_id = ?", UUID.class, user);
    assertThat(remaining)
        .as("revoked tokens stay until they expire, so reuse detection keeps working")
        .containsExactlyInAnyOrder(justExpired, revokedButValid, active)
        .doesNotContain(longExpired);
  }
}

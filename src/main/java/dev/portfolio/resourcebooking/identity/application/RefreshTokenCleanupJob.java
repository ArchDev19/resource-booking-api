package dev.portfolio.resourcebooking.identity.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Deletes refresh tokens that expired more than {@link #GRACE} ago.
 *
 * <p><b>Revoked tokens are kept until they expire</b> on purpose. Reuse detection (ADR-0003) needs
 * the consumed token: if an attacker replays a rotated token, it must still be found so the whole
 * family can be revoked. Deleting it early would turn that replay into a plain "unknown token" and
 * the session would survive.
 *
 * <p>Runs in batches, each in its own short transaction ({@link RefreshTokenService
 * #purgeExpiredBatch}), so a large backlog never holds long locks. With several instances, each
 * runs the job; the deletes are idempotent, so that is safe, merely redundant (ShedLock would fix
 * it if it mattered).
 */
@Component
class RefreshTokenCleanupJob {

  private static final Logger log = LoggerFactory.getLogger(RefreshTokenCleanupJob.class);

  static final Duration GRACE = Duration.ofDays(1);

  private final RefreshTokenService refreshTokens;
  private final Clock clock;
  private final int batchSize;

  RefreshTokenCleanupJob(
      RefreshTokenService refreshTokens,
      Clock clock,
      @Value("${app.security.refresh-token-cleanup.batch-size:5000}") int batchSize) {
    this.refreshTokens = refreshTokens;
    this.clock = clock;
    this.batchSize = batchSize;
  }

  @Scheduled(cron = "${app.security.refresh-token-cleanup.cron}", zone = "UTC")
  void scheduledRun() {
    purgeExpired();
  }

  /** Returns how many tokens were deleted. */
  int purgeExpired() {
    Instant cutoff = clock.instant().minus(GRACE);
    int total = 0;
    int deleted;
    do {
      deleted = refreshTokens.purgeExpiredBatch(cutoff, batchSize);
      total += deleted;
    } while (deleted == batchSize);
    log.info("Expired refresh tokens purged. deleted={} cutoff={}", total, cutoff);
    return total;
  }
}

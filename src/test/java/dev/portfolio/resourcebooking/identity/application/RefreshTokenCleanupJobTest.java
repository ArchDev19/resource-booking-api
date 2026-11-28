package dev.portfolio.resourcebooking.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class RefreshTokenCleanupJobTest {

  private static final Instant NOW = Instant.parse("2026-12-01T03:15:00Z");
  private final RefreshTokenService service = mock(RefreshTokenService.class);
  private final RefreshTokenCleanupJob job =
      new RefreshTokenCleanupJob(service, Clock.fixed(NOW, ZoneOffset.UTC), 100);

  @Test
  void keepsDeletingWhileBatchesAreFullAndUsesTheGracePeriod() {
    Instant cutoff = NOW.minus(RefreshTokenCleanupJob.GRACE);
    when(service.purgeExpiredBatch(cutoff, 100)).thenReturn(100, 100, 37);

    assertThat(job.purgeExpired()).isEqualTo(237);
    verify(service, times(3)).purgeExpiredBatch(cutoff, 100);
  }

  @Test
  void stopsAfterOneEmptyBatch() {
    assertThat(job.purgeExpired()).isZero();
    verify(service, times(1)).purgeExpiredBatch(NOW.minus(RefreshTokenCleanupJob.GRACE), 100);
  }
}

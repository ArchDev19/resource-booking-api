package dev.portfolio.resourcebooking.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.portfolio.resourcebooking.identity.domain.RefreshToken;
import dev.portfolio.resourcebooking.identity.domain.RefreshTokenRepository;
import dev.portfolio.resourcebooking.shared.security.JwtProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class RefreshTokenServiceTest {

  private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");
  private static final Duration TTL = Duration.ofDays(7);

  private final RefreshTokenRepository repository = mock(RefreshTokenRepository.class);
  private final RefreshTokenService service =
      new RefreshTokenService(
          repository,
          new JwtProperties(
              "test", Base64.getEncoder().encodeToString(new byte[32]), Duration.ofMinutes(5), TTL),
          Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void issuesOpaqueTokenAndPersistsOnlyItsHash() {
    String raw = service.issueNewFamily(UUID.randomUUID());

    var saved = ArgumentCaptor.forClass(RefreshToken.class);
    verify(repository).save(saved.capture());
    assertThat(raw).hasSize(43); // 32 random bytes, base64url without padding
    assertThat(saved.getValue().getExpiresAt()).isEqualTo(NOW.plus(TTL));
  }

  @Test
  void rejectsExpiredTokenWithoutConsumingIt() {
    String raw = "expired-token";
    RefreshToken expired =
        RefreshToken.issue(
            UUID.randomUUID(),
            UUID.randomUUID(),
            TokenHasher.sha256Hex(raw),
            NOW.minus(TTL).minusSeconds(1),
            TTL);
    when(repository.findByTokenHash(TokenHasher.sha256Hex(raw))).thenReturn(Optional.of(expired));

    assertThatThrownBy(() -> service.rotate(raw)).isInstanceOf(InvalidRefreshTokenException.class);
    verify(repository, never()).revokeIfActive(any(), any());
    verify(repository, never()).revokeFamily(any(), any());
  }

  @Test
  void tokenIsExpiredExactlyAtItsExpiryInstant() {
    RefreshToken token = RefreshToken.issue(UUID.randomUUID(), UUID.randomUUID(), "h", NOW, TTL);

    assertThat(token.isExpiredAt(NOW.plus(TTL).minusNanos(1))).isFalse();
    assertThat(token.isExpiredAt(NOW.plus(TTL))).isTrue();
  }
}

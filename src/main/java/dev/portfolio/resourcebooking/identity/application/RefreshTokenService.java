package dev.portfolio.resourcebooking.identity.application;

import dev.portfolio.resourcebooking.identity.domain.RefreshToken;
import dev.portfolio.resourcebooking.identity.domain.RefreshTokenRepository;
import dev.portfolio.resourcebooking.shared.security.JwtProperties;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Refresh token rotation with reuse detection, as recommended by the OAuth 2.0 Security BCP (RFC
 * 9700).
 *
 * <ol>
 *   <li>Every refresh consumes the presented token and issues a new one in the same family.
 *   <li>If an already-consumed token is presented again, either an attacker or the legitimate
 *       client is replaying a stolen copy, and we cannot tell which. The whole family is revoked,
 *       so both have to log in again.
 * </ol>
 */
@Service
public class RefreshTokenService {

  private static final Logger log = LoggerFactory.getLogger(RefreshTokenService.class);
  private static final int TOKEN_BYTES = 32;

  private final RefreshTokenRepository repository;
  private final JwtProperties properties;
  private final Clock clock;
  private final SecureRandom random = new SecureRandom();

  RefreshTokenService(RefreshTokenRepository repository, JwtProperties properties, Clock clock) {
    this.repository = repository;
    this.properties = properties;
    this.clock = clock;
  }

  /** Starts a new token family (a new login). Returns the raw token, shown to the client once. */
  @Transactional
  public String issueNewFamily(UUID userId) {
    return issue(userId, UUID.randomUUID(), clock.instant());
  }

  /**
   * Consumes {@code rawToken} and returns its successor.
   *
   * <p>{@code noRollbackFor} is essential: when reuse is detected we revoke the family and
   * <em>then</em> throw. Without it, the exception would roll back the revocation.
   */
  @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
  public Rotation rotate(String rawToken) {
    Instant now = clock.instant();
    RefreshToken current = find(rawToken).orElseThrow(InvalidRefreshTokenException::new);

    if (current.isRevoked()) {
      revokeFamilyAfterReuse(current, now);
    }
    if (current.isExpiredAt(now)) {
      throw new InvalidRefreshTokenException();
    }
    if (repository.revokeIfActive(current.getId(), now) == 0) {
      // Lost a race: a concurrent request consumed the same token first. That is also reuse.
      revokeFamilyAfterReuse(current, now);
    }
    String successor = issue(current.getUserId(), current.getFamilyId(), now);
    return new Rotation(current.getUserId(), successor);
  }

  /** Logout: revokes the whole session. Unknown tokens are ignored (idempotent, no oracle). */
  @Transactional
  public void revokeFamilyOf(String rawToken) {
    find(rawToken)
        .ifPresent(token -> repository.revokeFamily(token.getFamilyId(), clock.instant()));
  }

  private void revokeFamilyAfterReuse(RefreshToken token, Instant now) {
    int revoked = repository.revokeFamily(token.getFamilyId(), now);
    log.warn(
        "Refresh token reuse detected; revoked token family. userId={} familyId={} revoked={}",
        token.getUserId(),
        token.getFamilyId(),
        revoked);
    throw new InvalidRefreshTokenException();
  }

  private Optional<RefreshToken> find(String rawToken) {
    return repository.findByTokenHash(TokenHasher.sha256Hex(rawToken));
  }

  private String issue(UUID userId, UUID familyId, Instant now) {
    byte[] bytes = new byte[TOKEN_BYTES];
    random.nextBytes(bytes);
    String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    repository.save(
        RefreshToken.issue(
            userId, familyId, TokenHasher.sha256Hex(raw), now, properties.refreshTokenTtl()));
    return raw;
  }

  /** Result of a rotation: whose token it was and the new raw refresh token. */
  public record Rotation(UUID userId, String refreshToken) {}

  /** One batch of the expired-token purge, in its own short transaction. */
  @Transactional
  public int purgeExpiredBatch(Instant cutoff, int batchSize) {
    return repository.deleteExpiredBefore(cutoff, batchSize);
  }
}

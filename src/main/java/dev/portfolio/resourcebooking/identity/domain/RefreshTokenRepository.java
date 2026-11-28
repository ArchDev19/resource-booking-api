package dev.portfolio.resourcebooking.identity.domain;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

  Optional<RefreshToken> findByTokenHash(String tokenHash);

  /**
   * Atomic compare-and-set: revokes the token only if it is still active.
   *
   * <p>Returns 1 for the single caller that wins and 0 for everyone else. When two requests race on
   * the same token, PostgreSQL row locking makes the second UPDATE wait, re-check {@code revokedAt
   * IS NULL} and affect 0 rows. No explicit lock is needed.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("UPDATE RefreshToken t SET t.revokedAt = :now WHERE t.id = :id AND t.revokedAt IS NULL")
  int revokeIfActive(@Param("id") UUID id, @Param("now") Instant now);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      "UPDATE RefreshToken t SET t.revokedAt = :now"
          + " WHERE t.familyId = :familyId AND t.revokedAt IS NULL")
  int revokeFamily(@Param("familyId") UUID familyId, @Param("now") Instant now);

  /**
   * Deletes up to {@code batchSize} tokens that expired before {@code cutoff}. Small batches keep
   * each transaction and its row locks short, even with millions of old rows.
   */
  @Modifying
  @Query(
      value =
          """
          DELETE FROM refresh_token
          WHERE id IN (SELECT id FROM refresh_token WHERE expires_at < :cutoff LIMIT :batchSize)
          """,
      nativeQuery = true)
  int deleteExpiredBefore(@Param("cutoff") Instant cutoff, @Param("batchSize") int batchSize);
}

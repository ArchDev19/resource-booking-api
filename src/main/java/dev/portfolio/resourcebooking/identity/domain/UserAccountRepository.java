package dev.portfolio.resourcebooking.identity.domain;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserAccountRepository extends JpaRepository<UserAccount, UUID> {

  /** Expects an already-normalized email (see {@link UserAccount#normalizeEmail}). */
  Optional<UserAccount> findByEmail(String email);

  boolean existsByEmail(String email);
}

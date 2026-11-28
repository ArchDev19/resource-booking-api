package dev.portfolio.resourcebooking.identity.application;

import dev.portfolio.resourcebooking.identity.domain.UserAccount;
import dev.portfolio.resourcebooking.identity.domain.UserAccountRepository;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Public port of the identity module for other modules (ADR-0001). They get {@link UserSummary}
 * values, never the {@link UserAccount} entity or its repository.
 */
@Service
public class UserDirectory {

  private final UserAccountRepository users;

  UserDirectory(UserAccountRepository users) {
    this.users = users;
  }

  @Transactional(readOnly = true)
  public Optional<UserSummary> findByEmail(String email) {
    return users.findByEmail(UserAccount.normalizeEmail(email)).map(UserDirectory::toSummary);
  }

  /**
   * One {@code WHERE id IN (...)} query for a whole page of ids. Callers use it to decorate a list
   * with user data without an N+1 query per row.
   */
  @Transactional(readOnly = true)
  public Map<UUID, UserSummary> findAllById(Collection<UUID> ids) {
    if (ids.isEmpty()) {
      return Map.of();
    }
    return users.findAllById(ids).stream()
        .map(UserDirectory::toSummary)
        .collect(Collectors.toMap(UserSummary::id, Function.identity()));
  }

  private static UserSummary toSummary(UserAccount account) {
    return new UserSummary(account.getId(), account.getEmail(), account.getDisplayName());
  }
}

package dev.portfolio.resourcebooking.identity.application;

import dev.portfolio.resourcebooking.identity.domain.UserAccount;
import dev.portfolio.resourcebooking.identity.domain.UserAccountRepository;
import dev.portfolio.resourcebooking.shared.security.JwtProperties;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Use cases of the identity module: register, login, refresh, logout.
 *
 * <p>These methods are deliberately <b>not</b> {@code @Transactional}. Bcrypt is slow on purpose
 * (~100 ms), and a surrounding transaction would hold a pooled database connection for the whole
 * hash. Each repository call and {@link RefreshTokenService} method runs in its own short
 * transaction instead.
 */
@Service
public class AuthService {

  private static final Logger log = LoggerFactory.getLogger(AuthService.class);

  private final UserAccountRepository users;
  private final PasswordEncoder passwordEncoder;
  private final PasswordPolicy passwordPolicy;
  private final AccessTokenIssuer accessTokenIssuer;
  private final RefreshTokenService refreshTokens;
  private final JwtProperties jwtProperties;
  private final Clock clock;

  /**
   * Compared against when the email is unknown, so "unknown email" and "wrong password" take the
   * same (bcrypt) time. Otherwise response timing would reveal which emails exist.
   */
  private final String dummyPasswordHash;

  AuthService(
      UserAccountRepository users,
      PasswordEncoder passwordEncoder,
      PasswordPolicy passwordPolicy,
      AccessTokenIssuer accessTokenIssuer,
      RefreshTokenService refreshTokens,
      JwtProperties jwtProperties,
      Clock clock) {
    this.users = users;
    this.passwordEncoder = passwordEncoder;
    this.passwordPolicy = passwordPolicy;
    this.accessTokenIssuer = accessTokenIssuer;
    this.refreshTokens = refreshTokens;
    this.jwtProperties = jwtProperties;
    this.clock = clock;
    this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
  }

  /**
   * Creates an account. The pre-check gives a clear error in the common case. The unique constraint
   * covers the race in which two concurrent registrations both pass the pre-check.
   */
  public UserAccount register(String email, String password, String displayName) {
    passwordPolicy.validate(password);
    String normalizedEmail = UserAccount.normalizeEmail(email);
    if (users.existsByEmail(normalizedEmail)) {
      throw new EmailAlreadyRegisteredException();
    }
    UserAccount account =
        UserAccount.register(
            normalizedEmail, passwordEncoder.encode(password), displayName, clock.instant());
    try {
      users.saveAndFlush(account);
    } catch (DataIntegrityViolationException ex) {
      throw new EmailAlreadyRegisteredException();
    }
    log.info("User registered. userId={}", account.getId());
    return account;
  }

  public TokenPair login(String email, String password) {
    Optional<UserAccount> account = users.findByEmail(UserAccount.normalizeEmail(email));
    if (passwordPolicy.exceedsHashLimit(password)) {
      throw new InvalidCredentialsException();
    }
    String hash = account.map(UserAccount::getPasswordHash).orElse(dummyPasswordHash);
    boolean matches = passwordEncoder.matches(password, hash);
    if (account.isEmpty() || !matches) {
      log.info("Login failed. knownAccount={}", account.isPresent());
      throw new InvalidCredentialsException();
    }
    UUID userId = account.get().getId();
    return tokenPair(userId, refreshTokens.issueNewFamily(userId));
  }

  public TokenPair refresh(String refreshToken) {
    RefreshTokenService.Rotation rotation = refreshTokens.rotate(refreshToken);
    return tokenPair(rotation.userId(), rotation.refreshToken());
  }

  public void logout(String refreshToken) {
    refreshTokens.revokeFamilyOf(refreshToken);
  }

  private TokenPair tokenPair(UUID userId, String refreshToken) {
    return new TokenPair(
        accessTokenIssuer.issue(userId), jwtProperties.accessTokenTtl(), refreshToken);
  }

  /** Access token plus refresh token, returned by login and refresh. */
  public record TokenPair(String accessToken, Duration accessTokenTtl, String refreshToken) {}
}

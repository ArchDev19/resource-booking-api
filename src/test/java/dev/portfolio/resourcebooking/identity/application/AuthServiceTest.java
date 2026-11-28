package dev.portfolio.resourcebooking.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.portfolio.resourcebooking.identity.domain.UserAccount;
import dev.portfolio.resourcebooking.identity.domain.UserAccountRepository;
import dev.portfolio.resourcebooking.shared.security.JwtProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Pure unit tests: collaborators are mocked, no Spring context, no database. */
class AuthServiceTest {

  private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");
  private static final String STRONG_PASSWORD = "correct-horse-battery";

  private final UserAccountRepository users = mock(UserAccountRepository.class);
  private final PasswordEncoder encoder = mock(PasswordEncoder.class);
  private final AccessTokenIssuer accessTokens = mock(AccessTokenIssuer.class);
  private final RefreshTokenService refreshTokens = mock(RefreshTokenService.class);
  private AuthService service;

  @BeforeEach
  void setUp() {
    when(encoder.encode(anyString())).thenReturn("{bcrypt}hash");
    var jwt =
        new JwtProperties(
            "test",
            Base64.getEncoder().encodeToString(new byte[32]),
            Duration.ofMinutes(15),
            Duration.ofDays(7));
    service =
        new AuthService(
            users,
            encoder,
            new PasswordPolicy(),
            accessTokens,
            refreshTokens,
            jwt,
            Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  void registerNormalizesEmailAndHashesPassword() {
    UserAccount account = service.register("  Ana@Example.COM ", STRONG_PASSWORD, " Ana ");

    assertThat(account.getEmail()).isEqualTo("ana@example.com");
    assertThat(account.getDisplayName()).isEqualTo("Ana");
    assertThat(account.getPasswordHash()).isEqualTo("{bcrypt}hash");
    assertThat(account.getCreatedAt()).isEqualTo(NOW);
    verify(users).saveAndFlush(account);
  }

  @Test
  void registerRejectsExistingEmailBeforeHashing() {
    when(users.existsByEmail("ana@example.com")).thenReturn(true);

    assertThatThrownBy(() -> service.register("ana@example.com", STRONG_PASSWORD, "Ana"))
        .isInstanceOf(EmailAlreadyRegisteredException.class);
    verify(encoder, never()).encode(STRONG_PASSWORD);
  }

  @Test
  void registerTranslatesUniqueConstraintRaceIntoConflict() {
    when(users.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("uk"));

    assertThatThrownBy(() -> service.register("ana@example.com", STRONG_PASSWORD, "Ana"))
        .isInstanceOf(EmailAlreadyRegisteredException.class);
  }

  @Test
  void registerRejectsWeakPassword() {
    assertThatThrownBy(() -> service.register("ana@example.com", "short", "Ana"))
        .isInstanceOf(WeakPasswordException.class);
  }

  @Test
  void loginWithUnknownEmailStillRunsPasswordHashToEqualizeTiming() {
    when(users.findByEmail("ghost@example.com")).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.login("ghost@example.com", STRONG_PASSWORD))
        .isInstanceOf(InvalidCredentialsException.class);
    verify(encoder).matches(eq(STRONG_PASSWORD), anyString());
  }

  @Test
  void loginWithWrongPasswordFailsWithSameError() {
    var account = UserAccount.register("ana@example.com", "{bcrypt}real", "Ana", NOW);
    when(users.findByEmail("ana@example.com")).thenReturn(Optional.of(account));
    when(encoder.matches(STRONG_PASSWORD, "{bcrypt}real")).thenReturn(false);

    assertThatThrownBy(() -> service.login("ana@example.com", STRONG_PASSWORD))
        .isInstanceOf(InvalidCredentialsException.class)
        .hasMessage("Invalid email or password");
    verify(refreshTokens, never()).issueNewFamily(any());
  }

  @Test
  void loginWithValidCredentialsIssuesBothTokens() {
    var account = UserAccount.register("ana@example.com", "{bcrypt}real", "Ana", NOW);
    when(users.findByEmail("ana@example.com")).thenReturn(Optional.of(account));
    when(encoder.matches(STRONG_PASSWORD, "{bcrypt}real")).thenReturn(true);
    when(accessTokens.issue(account.getId())).thenReturn("access");
    when(refreshTokens.issueNewFamily(account.getId())).thenReturn("refresh");

    AuthService.TokenPair pair = service.login("ANA@example.com", STRONG_PASSWORD);

    assertThat(pair.accessToken()).isEqualTo("access");
    assertThat(pair.refreshToken()).isEqualTo("refresh");
    assertThat(pair.accessTokenTtl()).isEqualTo(Duration.ofMinutes(15));
  }

  @Test
  void loginRejectsPasswordsTooLongToHashWithoutCallingBcrypt() {
    assertThatThrownBy(() -> service.login("ana@example.com", "😀".repeat(19)))
        .isInstanceOf(InvalidCredentialsException.class);
    verify(encoder, never()).matches(anyString(), anyString());
  }
}

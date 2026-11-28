package dev.portfolio.resourcebooking.identity.api;

import dev.portfolio.resourcebooking.identity.application.AuthService.TokenPair;
import dev.portfolio.resourcebooking.identity.application.PasswordPolicy;
import dev.portfolio.resourcebooking.identity.domain.UserAccount;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

/**
 * Request and response contracts of the identity API. They are separate from the JPA entities, so
 * persistence can change without breaking clients, and fields such as {@code passwordHash} can
 * never leak.
 *
 * <p>Request records that carry passwords override {@code toString()}. A record would otherwise
 * print the password if it ever reached a log line.
 */
final class AuthDtos {

  private AuthDtos() {}

  record RegisterRequest(
      @NotBlank @Email @Size(max = 254) @Schema(example = "ana.lopez@acme.test") String email,
      @NotBlank
          @Size(min = PasswordPolicy.MIN_LENGTH, max = PasswordPolicy.MAX_LENGTH)
          @Schema(example = "correct-horse-battery-staple")
          String password,
      @NotBlank @Size(max = 100) @Schema(example = "Ana López") String displayName) {

    @Override
    public String toString() {
      return "RegisterRequest[email=%s, password=******, displayName=%s]"
          .formatted(email, displayName);
    }
  }

  record LoginRequest(
      @NotBlank @Email @Size(max = 254) @Schema(example = "ana.lopez@acme.test") String email,
      @NotBlank @Size(max = 128) @Schema(example = "correct-horse-battery-staple")
          String password) {

    @Override
    public String toString() {
      return "LoginRequest[email=%s, password=******]".formatted(email);
    }
  }

  record RefreshTokenRequest(@NotBlank @Size(max = 128) String refreshToken) {

    @Override
    public String toString() {
      return "RefreshTokenRequest[refreshToken=******]";
    }
  }

  record TokenResponse(
      String accessToken,
      @Schema(example = "Bearer") String tokenType,
      @Schema(description = "Access token lifetime in seconds", example = "900") long expiresIn,
      String refreshToken) {

    static TokenResponse from(TokenPair pair) {
      return new TokenResponse(
          pair.accessToken(), "Bearer", pair.accessTokenTtl().toSeconds(), pair.refreshToken());
    }
  }

  record UserResponse(UUID id, String email, String displayName, Instant createdAt) {

    static UserResponse from(UserAccount account) {
      return new UserResponse(
          account.getId(), account.getEmail(), account.getDisplayName(), account.getCreatedAt());
    }
  }
}

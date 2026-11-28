package dev.portfolio.resourcebooking.shared.security;

import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;

/** Extracts the caller's user id (the {@code sub} claim) from a validated access token. */
public final class AuthenticatedUser {

  private AuthenticatedUser() {}

  public static UUID idOf(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }
}

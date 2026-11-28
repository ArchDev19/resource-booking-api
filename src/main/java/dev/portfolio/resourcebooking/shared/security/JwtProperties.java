package dev.portfolio.resourcebooking.shared.security;

import java.time.Duration;
import java.util.Base64;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * JWT settings, bound from {@code app.security.jwt.*} and validated at startup: misconfiguration
 * fails fast instead of producing weak tokens.
 *
 * @param issuer value of the {@code iss} claim, verified on every request
 * @param secret Base64-encoded HMAC-SHA256 key of at least 256 bits ({@code openssl rand -base64
 *     32})
 * @param accessTokenTtl lifetime of access tokens (short: they cannot be revoked)
 * @param refreshTokenTtl lifetime of refresh tokens (revocable, stored hashed)
 */
@ConfigurationProperties("app.security.jwt")
public record JwtProperties(
    String issuer, String secret, Duration accessTokenTtl, Duration refreshTokenTtl) {

  static final int MIN_KEY_BYTES = 32;
  private static final String HMAC_SHA256 = "HmacSHA256";

  public JwtProperties {
    requireText(issuer, "issuer");
    requirePositive(accessTokenTtl, "access-token-ttl");
    requirePositive(refreshTokenTtl, "refresh-token-ttl");
    decodeKey(secret); // validates eagerly
  }

  public SecretKey signingKey() {
    return new SecretKeySpec(decodeKey(secret), HMAC_SHA256);
  }

  private static byte[] decodeKey(String secret) {
    byte[] key;
    try {
      key = Base64.getDecoder().decode(secret == null ? "" : secret.strip());
    } catch (IllegalArgumentException ex) {
      throw invalidSecret();
    }
    if (key.length < MIN_KEY_BYTES) {
      throw invalidSecret();
    }
    return key;
  }

  private static IllegalArgumentException invalidSecret() {
    return new IllegalArgumentException(
        "app.security.jwt.secret (JWT_SECRET) must be a Base64-encoded key of at least "
            + (MIN_KEY_BYTES * 8)
            + " bits. Generate one with: openssl rand -base64 32");
  }

  private static void requireText(String value, String name) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("app.security.jwt." + name + " must not be blank");
    }
  }

  private static void requirePositive(Duration value, String name) {
    if (value == null || value.isNegative() || value.isZero()) {
      throw new IllegalArgumentException("app.security.jwt." + name + " must be positive");
    }
  }

  /** Records print every component by default; the secret must never reach logs. */
  @Override
  public String toString() {
    return "JwtProperties[issuer=%s, secret=******, accessTokenTtl=%s, refreshTokenTtl=%s]"
        .formatted(issuer, accessTokenTtl, refreshTokenTtl);
  }
}

package dev.portfolio.resourcebooking.shared.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class JwtPropertiesTest {

  private static final Duration TTL = Duration.ofMinutes(15);
  private static final String VALID_SECRET = Base64.getEncoder().encodeToString(new byte[32]);

  @Test
  void acceptsKeyOfExactly256Bits() {
    var properties = new JwtProperties("issuer", VALID_SECRET, TTL, TTL);

    assertThat(properties.signingKey().getEncoded()).hasSize(32);
    assertThat(properties.signingKey().getAlgorithm()).isEqualTo("HmacSHA256");
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"not base64 !!", "${JWT_SECRET}"})
  void rejectsMissingOrMalformedSecret(String secret) {
    assertThatThrownBy(() -> new JwtProperties("issuer", secret, TTL, TTL))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("openssl rand -base64 32");
  }

  @Test
  void rejectsKeyShorterThan256Bits() {
    String shortKey = Base64.getEncoder().encodeToString(new byte[31]);

    assertThatThrownBy(() -> new JwtProperties("issuer", shortKey, TTL, TTL))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void rejectsNonPositiveTtlAndBlankIssuer() {
    assertThatThrownBy(() -> new JwtProperties("issuer", VALID_SECRET, Duration.ZERO, TTL))
        .hasMessageContaining("access-token-ttl");
    assertThatThrownBy(() -> new JwtProperties("issuer", VALID_SECRET, TTL, null))
        .hasMessageContaining("refresh-token-ttl");
    assertThatThrownBy(() -> new JwtProperties(" ", VALID_SECRET, TTL, TTL))
        .hasMessageContaining("issuer");
  }

  @Test
  void toStringNeverRevealsTheSecret() {
    var properties = new JwtProperties("issuer", VALID_SECRET, TTL, TTL);

    assertThat(properties.toString()).doesNotContain(VALID_SECRET).contains("******");
  }
}

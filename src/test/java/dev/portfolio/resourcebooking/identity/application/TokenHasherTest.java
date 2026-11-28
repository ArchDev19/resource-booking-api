package dev.portfolio.resourcebooking.identity.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TokenHasherTest {

  @Test
  void producesKnownSha256HexDigest() {
    // Reference value from `printf abc | sha256sum`
    assertThat(TokenHasher.sha256Hex("abc"))
        .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
  }

  @Test
  void isDeterministicAndFixedLength() {
    assertThat(TokenHasher.sha256Hex("token"))
        .isEqualTo(TokenHasher.sha256Hex("token"))
        .hasSize(64);
  }
}

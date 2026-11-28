package dev.portfolio.resourcebooking.identity.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * SHA-256 for refresh tokens.
 *
 * <p>A fast hash is correct here, unlike for passwords. Tokens are 256 random bits, so brute force
 * is infeasible and salting or key stretching adds nothing. A fast hash also allows an indexed
 * lookup by hash.
 */
final class TokenHasher {

  private TokenHasher() {}

  static String sha256Hex(String value) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException ex) {
      throw new IllegalStateException("SHA-256 is guaranteed by the Java platform", ex);
    }
  }
}

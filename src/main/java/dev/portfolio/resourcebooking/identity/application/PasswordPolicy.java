package dev.portfolio.resourcebooking.identity.application;

import java.nio.charset.StandardCharsets;
import org.springframework.stereotype.Component;

/**
 * Password rules, following NIST SP 800-63B: <b>length over composition</b>. There are no "one
 * uppercase + one symbol" rules, which push users toward predictable patterns.
 *
 * <ul>
 *   <li>Minimum 12 characters.
 *   <li>Maximum 64 characters <em>and</em> 72 UTF-8 bytes. Bcrypt only uses the first 72 bytes, so
 *       anything longer would silently be ignored. Spring Security rejects it outright.
 * </ul>
 *
 * Possible improvement: reject passwords found in breach corpora (e.g. a k-anonymity lookup against
 * Have I Been Pwned).
 */
@Component
public class PasswordPolicy {

  public static final int MIN_LENGTH = 12;
  public static final int MAX_LENGTH = 64;
  static final int MAX_BCRYPT_BYTES = 72;

  public void validate(String password) {
    if (password == null || password.codePointCount(0, password.length()) < MIN_LENGTH) {
      throw new WeakPasswordException(
          "Password must be at least " + MIN_LENGTH + " characters long");
    }
    if (password.codePointCount(0, password.length()) > MAX_LENGTH || exceedsHashLimit(password)) {
      throw new WeakPasswordException(
          "Password must be at most " + MAX_LENGTH + " characters long");
    }
  }

  /** True when the password cannot possibly be a valid stored password (too long to hash). */
  public boolean exceedsHashLimit(String password) {
    return password.getBytes(StandardCharsets.UTF_8).length > MAX_BCRYPT_BYTES;
  }
}

package dev.portfolio.resourcebooking.identity.application;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PasswordPolicyTest {

  private final PasswordPolicy policy = new PasswordPolicy();

  @ParameterizedTest
  @ValueSource(ints = {12, 30, 64})
  void acceptsLengthsWithinBounds(int length) {
    assertThatCode(() -> policy.validate("a".repeat(length))).doesNotThrowAnyException();
  }

  @ParameterizedTest
  @ValueSource(ints = {0, 1, 11})
  void rejectsTooShort(int length) {
    assertThatThrownBy(() -> policy.validate("a".repeat(length)))
        .isInstanceOf(WeakPasswordException.class)
        .hasMessageContaining("at least 12");
  }

  @Test
  void rejectsNull() {
    assertThatThrownBy(() -> policy.validate(null)).isInstanceOf(WeakPasswordException.class);
  }

  @Test
  void rejectsTooLong() {
    assertThatThrownBy(() -> policy.validate("a".repeat(65)))
        .isInstanceOf(WeakPasswordException.class)
        .hasMessageContaining("at most 64");
  }

  @Test
  void countsCodePointsNotUtf16Units() {
    // 12 emoji = 12 code points but 24 UTF-16 chars and 48 UTF-8 bytes: valid
    assertThatCode(() -> policy.validate("😀".repeat(12))).doesNotThrowAnyException();
  }

  @Test
  void rejectsPasswordsBeyondBcryptByteLimitEvenIfShortInCharacters() {
    // 19 emoji = 19 code points (under 64) but 76 UTF-8 bytes (over bcrypt's 72)
    String password = "😀".repeat(19);

    assertThatThrownBy(() -> policy.validate(password)).isInstanceOf(WeakPasswordException.class);
  }
}

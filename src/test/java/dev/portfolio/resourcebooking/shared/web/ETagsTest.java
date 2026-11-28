package dev.portfolio.resourcebooking.shared.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.portfolio.resourcebooking.shared.error.PreconditionFailedException;
import dev.portfolio.resourcebooking.shared.error.PreconditionRequiredException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class ETagsTest {

  @Test
  void formatsStrongETag() {
    assertThat(ETags.of(3)).isEqualTo("\"3\"");
  }

  @Test
  void parsesQuotedVersion() {
    assertThat(ETags.expectedVersion(" \"42\" ")).contains(42L);
  }

  @Test
  void wildcardMatchesAnyVersion() {
    assertThat(ETags.expectedVersion("*")).isEmpty();
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"  "})
  void missingHeaderRequiresPrecondition(String header) {
    assertThatThrownBy(() -> ETags.expectedVersion(header))
        .isInstanceOf(PreconditionRequiredException.class);
  }

  @ParameterizedTest
  @ValueSource(strings = {"3", "W/\"3\"", "\"abc\"", "\"\"", "\"3", "\"3\", \"4\""})
  void weakOrMalformedTagsNeverMatch(String header) {
    assertThatThrownBy(() -> ETags.expectedVersion(header))
        .isInstanceOf(PreconditionFailedException.class);
  }
}

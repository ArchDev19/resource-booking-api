package dev.portfolio.resourcebooking.resource.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ResourceSpecificationsTest {

  @ParameterizedTest(name = "\"{0}\" -> {1}")
  @CsvSource(
      delimiter = '|',
      value = {
        "Room     | %room%",
        "100%     | %100\\%%",
        "a_b      | %a\\_b%",
        "c:\\temp | %c:\\\\temp%"
      })
  void escapesLikeWildcardsAndLowercases(String term, String expected) {
    assertThat(ResourceSpecifications.containsPattern(term)).isEqualTo(expected);
  }
}

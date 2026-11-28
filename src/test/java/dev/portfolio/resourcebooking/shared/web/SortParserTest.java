package dev.portfolio.resourcebooking.shared.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Sort.Order;

class SortParserTest {

  private final SortParser parser =
      new SortParser(Map.of("name", "name", "created", "createdAt"), Sort.by("name"), "id");

  @Test
  void defaultSortGetsTieBreaker() {
    assertThat(parser.parse(null)).containsExactly(Order.asc("name"), Order.asc("id"));
    assertThat(parser.parse(List.of(" "))).containsExactly(Order.asc("name"), Order.asc("id"));
  }

  @Test
  void mapsPublicNamesAndDirections() {
    assertThat(parser.parse(List.of("-created", "name")))
        .containsExactly(Order.desc("createdAt"), Order.asc("name"), Order.asc("id"));
  }

  @Test
  void rejectsUnknownFieldsListingTheAllowedOnes() {
    assertThatThrownBy(() -> parser.parse(List.of("passwordHash")))
        .isInstanceOf(SortParser.InvalidSortException.class)
        .hasMessageContaining("'passwordHash'")
        .hasMessageContaining("Allowed: created, name");
  }

  @Test
  void rejectsInternalPropertyNamesThatAreNotPublic() {
    assertThatThrownBy(() -> parser.parse(List.of("createdAt")))
        .isInstanceOf(SortParser.InvalidSortException.class);
  }

  @Test
  void rejectsRepeatedFields() {
    assertThatThrownBy(() -> parser.parse(List.of("name", "-name")))
        .isInstanceOf(SortParser.InvalidSortException.class);
  }

  @Test
  void echoedFieldIsAbbreviated() {
    assertThatThrownBy(() -> parser.parse(List.of("x".repeat(500))))
        .hasMessageContaining("x".repeat(40) + "...")
        .hasMessageNotContaining("x".repeat(41));
  }
}

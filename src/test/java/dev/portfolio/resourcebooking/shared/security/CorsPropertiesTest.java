package dev.portfolio.resourcebooking.shared.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class CorsPropertiesTest {

  @Test
  void blankAndMissingValuesMeanNoOrigins() {
    assertThat(new CorsProperties(null).allowedOrigins()).isEmpty();
    assertThat(new CorsProperties(List.of(" ", "")).allowedOrigins()).isEmpty();
  }

  @Test
  void originsAreTrimmed() {
    assertThat(new CorsProperties(List.of(" https://a.test ")).allowedOrigins())
        .containsExactly("https://a.test");
  }

  @Test
  void wildcardsAreRefused() {
    assertThatThrownBy(() -> new CorsProperties(List.of("*")))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new CorsProperties(List.of("https://*.example.com")))
        .isInstanceOf(IllegalArgumentException.class);
  }
}

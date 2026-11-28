package dev.portfolio.resourcebooking.shared.security;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Browser origins allowed to call the API (e.g. {@code https://app.example.com}). Empty by default:
 * with no allowed origin, browsers block every cross-origin call. Wildcards are deliberately not
 * supported, so a misconfiguration cannot open the API to every site.
 */
@ConfigurationProperties("app.cors")
public record CorsProperties(List<String> allowedOrigins) {

  public CorsProperties {
    allowedOrigins =
        allowedOrigins == null
            ? List.of()
            : allowedOrigins.stream().map(String::strip).filter(o -> !o.isEmpty()).toList();
    if (allowedOrigins.stream().anyMatch(o -> o.contains("*"))) {
      throw new IllegalArgumentException("app.cors.allowed-origins must list exact origins");
    }
  }
}

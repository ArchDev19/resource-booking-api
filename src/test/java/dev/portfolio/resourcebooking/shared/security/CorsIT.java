package dev.portfolio.resourcebooking.shared.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.portfolio.resourcebooking.IntegrationTest;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

class CorsIT {

  private static final String ALLOWED = "https://app.example.test";

  @Nested
  @IntegrationTest
  @TestPropertySource(properties = "app.cors.allowed-origins=" + ALLOWED)
  class WithAllowedOrigin {

    @Autowired MockMvc mockMvc;

    @Test
    void preflightFromAllowedOriginSucceedsWithoutCredentials() throws Exception {
      mockMvc
          .perform(
              options("/api/v1/organizations")
                  .header(HttpHeaders.ORIGIN, ALLOWED)
                  .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "PUT")
                  .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "authorization,if-match"))
          .andExpect(status().isOk())
          .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, ALLOWED))
          .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS));
    }

    @Test
    void actualResponseExposesTheHeadersClientsNeed() throws Exception {
      mockMvc
          .perform(get("/api/v1/organizations").header(HttpHeaders.ORIGIN, ALLOWED))
          .andExpect(status().isUnauthorized())
          .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, ALLOWED))
          .andExpect(
              header()
                  .string(
                      HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS,
                      Matchers.allOf(
                          Matchers.containsString("ETag"),
                          Matchers.containsString("X-Request-Id"))));
    }

    @Test
    void preflightFromOtherOriginIsRejected() throws Exception {
      mockMvc
          .perform(
              options("/api/v1/organizations")
                  .header(HttpHeaders.ORIGIN, "https://evil.example.test")
                  .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
          .andExpect(status().isForbidden())
          .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }
  }

  @Nested
  @IntegrationTest
  class ByDefault {

    @Autowired MockMvc mockMvc;

    @Test
    void noOriginIsAllowed() throws Exception {
      mockMvc
          .perform(get("/api/v1/organizations").header(HttpHeaders.ORIGIN, ALLOWED))
          .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }
  }
}

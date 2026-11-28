package dev.portfolio.resourcebooking.shared.ratelimit;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.portfolio.resourcebooking.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@IntegrationTest
@TestPropertySource(
    properties = {"app.rate-limit.auth.capacity=3", "app.rate-limit.auth.refill-period=1h"})
class AuthRateLimitIT {

  private static final String BODY =
      """
      {"email":"brute@example.test","password":"guess-number-xyz"}
      """;

  @Autowired MockMvc mockMvc;

  @Test
  void blocksAClientAfterItsBudgetWithoutAffectingOthers() throws Exception {
    for (int attempt = 1; attempt <= 3; attempt++) {
      mockMvc.perform(login("10.0.0.1")).andExpect(status().isUnauthorized());
    }

    mockMvc
        .perform(login("10.0.0.1"))
        .andExpect(status().isTooManyRequests())
        .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
        .andExpect(jsonPath("$.code").value("rate-limit-exceeded"));

    mockMvc.perform(login("10.0.0.2")).andExpect(status().isUnauthorized());
  }

  @Test
  void doesNotLimitNonAuthEndpoints() throws Exception {
    for (int i = 0; i < 5; i++) {
      mockMvc
          .perform(get("/actuator/health").with(remoteAddr("10.0.0.3")))
          .andExpect(status().isOk());
    }
  }

  private static MockHttpServletRequestBuilder login(String ip) {
    return post("/api/v1/auth/login")
        .with(remoteAddr(ip))
        .contentType(MediaType.APPLICATION_JSON)
        .content(BODY);
  }

  private static org.springframework.test.web.servlet.request.RequestPostProcessor remoteAddr(
      String ip) {
    return request -> {
      request.setRemoteAddr(ip);
      return request;
    };
  }
}

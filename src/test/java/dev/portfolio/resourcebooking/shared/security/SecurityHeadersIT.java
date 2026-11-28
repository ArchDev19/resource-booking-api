package dev.portfolio.resourcebooking.shared.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.portfolio.resourcebooking.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class SecurityHeadersIT {

  @Autowired MockMvc mockMvc;

  @Test
  void apiResponsesCarryHardeningHeadersEvenOnErrors() throws Exception {
    mockMvc
        .perform(get("/api/v1/users/me"))
        .andExpect(status().isUnauthorized())
        .andExpect(
            header().string("Content-Security-Policy", SecurityConfig.API_CONTENT_SECURITY_POLICY))
        .andExpect(header().string("X-Content-Type-Options", "nosniff"))
        .andExpect(header().string("X-Frame-Options", "DENY"))
        .andExpect(header().string("Referrer-Policy", "no-referrer"))
        .andExpect(
            header().string("Permissions-Policy", "camera=(), microphone=(), geolocation=()"))
        .andExpect(
            header()
                .string(
                    HttpHeaders.CACHE_CONTROL, org.hamcrest.Matchers.containsString("no-store")))
        .andExpect(header().doesNotExist("Strict-Transport-Security"));
  }

  @Test
  void hstsIsSentOnlyOverHttps() throws Exception {
    mockMvc
        .perform(get("/actuator/health").secure(true))
        .andExpect(
            header().string("Strict-Transport-Security", "max-age=31536000 ; includeSubDomains"));
  }

  @Test
  void swaggerUiIsNotBrokenByTheStrictApiPolicy() throws Exception {
    mockMvc
        .perform(get("/swagger-ui/index.html"))
        .andExpect(status().isOk())
        .andExpect(header().doesNotExist("Content-Security-Policy"));
  }
}

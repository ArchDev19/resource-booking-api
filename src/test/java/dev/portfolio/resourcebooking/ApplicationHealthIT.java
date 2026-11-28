package dev.portfolio.resourcebooking;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.portfolio.resourcebooking.shared.web.CorrelationIdFilter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

@IntegrationTest
class ApplicationHealthIT {

  @Autowired private MockMvc mockMvc;

  @ParameterizedTest
  @ValueSource(
      strings = {"/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness"})
  void healthEndpointsReportUp(String path) throws Exception {
    mockMvc
        .perform(MockMvcRequestBuilders.get(path))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("UP"))
        .andExpect(header().exists(CorrelationIdFilter.HEADER));
  }

  @Test
  void healthDoesNotLeakComponentDetails() throws Exception {
    mockMvc
        .perform(MockMvcRequestBuilders.get("/actuator/health"))
        .andExpect(jsonPath("$.components").doesNotExist());
  }

  @Test
  void nonAllowlistedActuatorEndpointsRequireAuthentication() throws Exception {
    mockMvc
        .perform(MockMvcRequestBuilders.get("/actuator/env"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void nonAllowlistedActuatorEndpointsAreNotExposedEvenWhenAuthenticated() throws Exception {
    mockMvc
        .perform(MockMvcRequestBuilders.get("/actuator/env").with(jwt()))
        .andExpect(status().isNotFound());
  }
}

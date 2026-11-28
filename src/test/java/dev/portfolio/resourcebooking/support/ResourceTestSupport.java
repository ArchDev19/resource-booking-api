package dev.portfolio.resourcebooking.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import dev.portfolio.resourcebooking.support.OrganizationTestSupport.TestUser;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** Creates resources through the real HTTP API. */
public final class ResourceTestSupport {

  private ResourceTestSupport() {}

  public static UUID createResource(
      MockMvc mockMvc, TestUser manager, UUID organizationId, boolean requiresApproval)
      throws Exception {
    String body =
        mockMvc
            .perform(
                post("/api/v1/organizations/{org}/resources", organizationId)
                    .header(HttpHeaders.AUTHORIZATION, manager.bearer())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {"name":"Room %s","type":"ROOM","capacity":6,"requiresApproval":%s}
                        """
                            .formatted(UUID.randomUUID(), requiresApproval)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return UUID.fromString(JsonPath.read(body, "$.id"));
  }
}

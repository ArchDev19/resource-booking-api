package dev.portfolio.resourcebooking.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import dev.portfolio.resourcebooking.support.AuthTestSupport.Tokens;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** Builds organizations and memberships through the real HTTP API. */
public final class OrganizationTestSupport {

  private OrganizationTestSupport() {}

  /** A registered, logged-in user. */
  public record TestUser(UUID id, String email, Tokens tokens) {
    public String bearer() {
      return tokens.bearer();
    }
  }

  public static TestUser newUser(MockMvc mockMvc) throws Exception {
    String email = AuthTestSupport.uniqueEmail();
    AuthTestSupport.register(mockMvc, email);
    Tokens tokens = AuthTestSupport.login(mockMvc, email);
    String me =
        mockMvc
            .perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, tokens.bearer()))
            .andReturn()
            .getResponse()
            .getContentAsString();
    return new TestUser(UUID.fromString(JsonPath.read(me, "$.id")), email, tokens);
  }

  public static String uniqueSlug() {
    return "org-" + UUID.randomUUID().toString().substring(0, 8);
  }

  /** Creates an organization owned (ADMIN) by {@code admin} and returns its id. */
  public static UUID createOrganization(MockMvc mockMvc, TestUser admin) throws Exception {
    String body =
        mockMvc
            .perform(
                post("/api/v1/organizations")
                    .header(HttpHeaders.AUTHORIZATION, admin.bearer())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {"name":"Test Org","slug":"%s"}
                        """
                            .formatted(uniqueSlug())))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return UUID.fromString(JsonPath.read(body, "$.id"));
  }

  public static void addMember(
      MockMvc mockMvc, TestUser admin, UUID organizationId, TestUser user, String role)
      throws Exception {
    mockMvc
        .perform(
            post("/api/v1/organizations/{id}/members", organizationId)
                .header(HttpHeaders.AUTHORIZATION, admin.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"email":"%s","role":"%s"}
                    """
                        .formatted(user.email(), role)))
        .andExpect(status().isCreated());
  }
}

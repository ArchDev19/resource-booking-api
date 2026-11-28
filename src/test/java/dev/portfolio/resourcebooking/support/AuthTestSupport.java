package dev.portfolio.resourcebooking.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** Helpers that drive the real HTTP auth endpoints, so tests use tokens exactly like clients. */
public final class AuthTestSupport {

  public static final String PASSWORD = "correct-horse-battery-staple";

  private AuthTestSupport() {}

  /** Unique per call, so tests sharing one database never collide. */
  public static String uniqueEmail() {
    return "user-" + UUID.randomUUID() + "@example.test";
  }

  public static void register(MockMvc mockMvc, String email) throws Exception {
    mockMvc
        .perform(
            post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"email":"%s","password":"%s","displayName":"Test User"}
                    """
                        .formatted(email, PASSWORD)))
        .andExpect(status().isCreated());
  }

  public static Tokens login(MockMvc mockMvc, String email) throws Exception {
    String body =
        mockMvc
            .perform(
                post("/api/v1/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {"email":"%s","password":"%s"}
                        """
                            .formatted(email, PASSWORD)))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return new Tokens(JsonPath.read(body, "$.accessToken"), JsonPath.read(body, "$.refreshToken"));
  }

  public static Tokens registerAndLogin(MockMvc mockMvc) throws Exception {
    String email = uniqueEmail();
    register(mockMvc, email);
    return login(mockMvc, email);
  }

  public record Tokens(String accessToken, String refreshToken) {
    public String bearer() {
      return "Bearer " + accessToken;
    }
  }
}

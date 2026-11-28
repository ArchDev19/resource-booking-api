package dev.portfolio.resourcebooking.identity.api;

import static dev.portfolio.resourcebooking.support.AuthTestSupport.PASSWORD;
import static dev.portfolio.resourcebooking.support.AuthTestSupport.login;
import static dev.portfolio.resourcebooking.support.AuthTestSupport.register;
import static dev.portfolio.resourcebooking.support.AuthTestSupport.registerAndLogin;
import static dev.portfolio.resourcebooking.support.AuthTestSupport.uniqueEmail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import dev.portfolio.resourcebooking.IntegrationTest;
import dev.portfolio.resourcebooking.support.AuthTestSupport.Tokens;
import java.time.Instant;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** End-to-end auth flows over HTTP against real PostgreSQL. */
@IntegrationTest
class AuthFlowIT {

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired JwtEncoder jwtEncoder;

  @Nested
  class Register {

    @Test
    void createsAccountWithNormalizedEmailAndNeverReturnsPasswordData() throws Exception {
      String email = uniqueEmail();

      postJson("/api/v1/auth/register", registerBody(email.toUpperCase()))
          .andExpect(status().isCreated())
          .andExpect(header().string(HttpHeaders.LOCATION, "/api/v1/users/me"))
          .andExpect(jsonPath("$.id").exists())
          .andExpect(jsonPath("$.email").value(email))
          .andExpect(jsonPath("$.password").doesNotExist())
          .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void createdAtReturnedOnRegistrationMatchesThePersistedValue() throws Exception {
      String email = uniqueEmail();
      String created =
          postJson("/api/v1/auth/register", registerBody(email))
              .andReturn()
              .getResponse()
              .getContentAsString();
      Tokens tokens = login(mockMvc, email);
      String profile =
          mockMvc
              .perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, tokens.bearer()))
              .andReturn()
              .getResponse()
              .getContentAsString();

      assertThat((String) JsonPath.read(created, "$.createdAt"))
          .isEqualTo(JsonPath.read(profile, "$.createdAt"));
    }

    @Test
    void storesOnlyABcryptHashOfThePassword() throws Exception {
      String email = uniqueEmail();
      register(mockMvc, email);

      String stored =
          jdbc.queryForObject(
              "SELECT password_hash FROM user_account WHERE email = ?", String.class, email);

      assertThat(stored).startsWith("{bcrypt}$2").doesNotContain(PASSWORD);
    }

    @Test
    void rejectsDuplicateEmailCaseInsensitively() throws Exception {
      String email = uniqueEmail();
      register(mockMvc, email);

      postJson("/api/v1/auth/register", registerBody(email.toUpperCase()))
          .andExpect(status().isConflict())
          .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
          .andExpect(jsonPath("$.code").value("email-already-registered"));
    }

    @Test
    void reportsEveryInvalidFieldAsProblemDetails() throws Exception {
      postJson(
              "/api/v1/auth/register",
              """
              {"email":"not-an-email","password":"short","displayName":""}
              """)
          .andExpect(status().isBadRequest())
          .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
          .andExpect(jsonPath("$.code").value("validation-failed"))
          .andExpect(jsonPath("$.requestId").exists())
          .andExpect(
              jsonPath("$.errors[*].field")
                  .value(containsInAnyOrder("email", "password", "displayName")));
    }

    @Test
    void rejectsMalformedJsonWithoutLeakingParserDetails() throws Exception {
      postJson("/api/v1/auth/register", "{\"email\": ")
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("bad-request"))
          .andExpect(jsonPath("$.detail").value("Failed to read request"))
          .andExpect(jsonPath("$.trace").doesNotExist());
    }
  }

  @Nested
  class Login {

    @Test
    void returnsTokensThatAreNotCacheable() throws Exception {
      String email = uniqueEmail();
      register(mockMvc, email);

      postJson("/api/v1/auth/login", loginBody(email, PASSWORD))
          .andExpect(status().isOk())
          .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
          .andExpect(jsonPath("$.tokenType").value("Bearer"))
          .andExpect(jsonPath("$.expiresIn").value(900))
          .andExpect(jsonPath("$.accessToken").isString())
          .andExpect(jsonPath("$.refreshToken").isString());
    }

    @Test
    void wrongPasswordAndUnknownEmailAreIndistinguishable() throws Exception {
      String email = uniqueEmail();
      register(mockMvc, email);

      String wrongPassword =
          postJson("/api/v1/auth/login", loginBody(email, "wrong-password-123"))
              .andExpect(status().isUnauthorized())
              .andReturn()
              .getResponse()
              .getContentAsString();
      String unknownEmail =
          postJson("/api/v1/auth/login", loginBody(uniqueEmail(), "wrong-password-123"))
              .andExpect(status().isUnauthorized())
              .andReturn()
              .getResponse()
              .getContentAsString();

      for (String body : new String[] {wrongPassword, unknownEmail}) {
        assertThat((String) JsonPath.read(body, "$.code")).isEqualTo("invalid-credentials");
        assertThat((String) JsonPath.read(body, "$.detail")).isEqualTo("Invalid email or password");
      }
    }
  }

  @Nested
  class AccessToken {

    @Test
    void grantsAccessToOwnProfile() throws Exception {
      String email = uniqueEmail();
      register(mockMvc, email);
      Tokens tokens = login(mockMvc, email);

      mockMvc
          .perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, tokens.bearer()))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.email").value(email));
    }

    @Test
    void missingTokenYieldsProblemDetailsWithBearerChallenge() throws Exception {
      mockMvc
          .perform(get("/api/v1/users/me"))
          .andExpect(status().isUnauthorized())
          .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
          .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
          .andExpect(jsonPath("$.code").value("unauthenticated"));
    }

    @Test
    void tamperedTokenIsRejected() throws Exception {
      Tokens tokens = registerAndLogin(mockMvc);
      String tampered = tokens.accessToken().substring(0, tokens.accessToken().length() - 2) + "xx";

      expectUnauthorized(tampered);
    }

    @Test
    void expiredTokenIsRejected() throws Exception {
      Instant past = Instant.now().minusSeconds(3600);
      String expired = sign(jwtEncoder, claims("resource-booking-api", past, past.plusSeconds(60)));

      expectUnauthorized(expired);
    }

    @Test
    void tokenFromAnotherIssuerIsRejected() throws Exception {
      Instant now = Instant.now();
      String foreign = sign(jwtEncoder, claims("evil-issuer", now, now.plusSeconds(600)));

      expectUnauthorized(foreign);
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() throws Exception {
      var otherKey = new SecretKeySpec(new byte[32], "HmacSHA256");
      var otherEncoder = new NimbusJwtEncoder(new ImmutableSecret<>(otherKey));
      Instant now = Instant.now();

      expectUnauthorized(
          sign(otherEncoder, claims("resource-booking-api", now, now.plusSeconds(600))));
    }

    private void expectUnauthorized(String token) throws Exception {
      mockMvc
          .perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
          .andExpect(status().isUnauthorized())
          .andExpect(jsonPath("$.code").value("unauthenticated"));
    }
  }

  @Nested
  class RefreshAndLogout {

    @Test
    void refreshRotatesTokens() throws Exception {
      Tokens tokens = registerAndLogin(mockMvc);

      String body =
          refresh(tokens.refreshToken())
              .andExpect(status().isOk())
              .andReturn()
              .getResponse()
              .getContentAsString();

      String newRefresh = JsonPath.read(body, "$.refreshToken");
      assertThat(newRefresh).isNotEqualTo(tokens.refreshToken());
      refresh(newRefresh).andExpect(status().isOk());
    }

    @Test
    void reusingAConsumedRefreshTokenRevokesTheWholeSession() throws Exception {
      Tokens tokens = registerAndLogin(mockMvc);
      String body = refresh(tokens.refreshToken()).andReturn().getResponse().getContentAsString();
      String legitimateSuccessor = JsonPath.read(body, "$.refreshToken");

      // An attacker replays the stolen, already-used token...
      refresh(tokens.refreshToken())
          .andExpect(status().isUnauthorized())
          .andExpect(jsonPath("$.code").value("invalid-refresh-token"));

      // ...so the successor is revoked too: the stolen session is dead.
      refresh(legitimateSuccessor).andExpect(status().isUnauthorized());
    }

    @Test
    void storesOnlyTheHashOfRefreshTokens() throws Exception {
      Tokens tokens = registerAndLogin(mockMvc);

      Integer rawMatches =
          jdbc.queryForObject(
              "SELECT count(*) FROM refresh_token WHERE token_hash = ?",
              Integer.class,
              tokens.refreshToken());

      assertThat(rawMatches).isZero();
    }

    @Test
    void logoutRevokesTheSessionAndIsIdempotent() throws Exception {
      Tokens tokens = registerAndLogin(mockMvc);

      postJson("/api/v1/auth/logout", refreshBody(tokens.refreshToken()))
          .andExpect(status().isNoContent());
      postJson("/api/v1/auth/logout", refreshBody(tokens.refreshToken()))
          .andExpect(status().isNoContent());
      postJson("/api/v1/auth/logout", refreshBody("unknown-token"))
          .andExpect(status().isNoContent());

      refresh(tokens.refreshToken()).andExpect(status().isUnauthorized());
    }

    @Test
    void unknownRefreshTokenIsRejected() throws Exception {
      refresh("does-not-exist").andExpect(status().isUnauthorized());
    }

    private ResultActions refresh(String refreshToken) throws Exception {
      return postJson("/api/v1/auth/refresh", refreshBody(refreshToken));
    }
  }

  private ResultActions postJson(String path, String json) throws Exception {
    return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(json));
  }

  private static String registerBody(String email) {
    return """
    {"email":"%s","password":"%s","displayName":"Test User"}
    """
        .formatted(email, PASSWORD);
  }

  private static String loginBody(String email, String password) {
    return """
    {"email":"%s","password":"%s"}
    """
        .formatted(email, password);
  }

  private static String refreshBody(String token) {
    return """
    {"refreshToken":"%s"}
    """
        .formatted(token);
  }

  private static JwtClaimsSet claims(String issuer, Instant issuedAt, Instant expiresAt) {
    return JwtClaimsSet.builder()
        .issuer(issuer)
        .subject(UUID.randomUUID().toString())
        .issuedAt(issuedAt)
        .expiresAt(expiresAt)
        .build();
  }

  private static String sign(JwtEncoder encoder, JwtClaimsSet claims) {
    JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
    return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
  }
}

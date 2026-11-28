package dev.portfolio.resourcebooking.organization.api;

import static dev.portfolio.resourcebooking.support.OrganizationTestSupport.addMember;
import static dev.portfolio.resourcebooking.support.OrganizationTestSupport.createOrganization;
import static dev.portfolio.resourcebooking.support.OrganizationTestSupport.newUser;
import static dev.portfolio.resourcebooking.support.OrganizationTestSupport.uniqueSlug;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import dev.portfolio.resourcebooking.IntegrationTest;
import dev.portfolio.resourcebooking.support.OrganizationTestSupport.TestUser;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@IntegrationTest
class OrganizationApiIT {

  private static final String POLICY =
      """
      {"maxBookingMinutes":120,"minNoticeMinutes":30,"maxAdvanceDays":14,
       "cancellationNoticeMinutes":240}
      """;

  @Autowired MockMvc mockMvc;

  TestUser admin;
  UUID orgId;

  @BeforeEach
  void setUp() throws Exception {
    admin = newUser(mockMvc);
    orgId = createOrganization(mockMvc, admin);
  }

  private ResultActions create(TestUser user, String name, String slug) throws Exception {
    return mockMvc.perform(
        post("/api/v1/organizations")
            .header(HttpHeaders.AUTHORIZATION, user.bearer())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"%s\",\"slug\":\"%s\"}".formatted(name, slug)));
  }

  private ResultActions putPolicy(TestUser user, UUID id, String body) throws Exception {
    return mockMvc.perform(
        put("/api/v1/organizations/{id}/booking-policy", id)
            .header(HttpHeaders.AUTHORIZATION, user.bearer())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  @Nested
  class Create {

    @Test
    void returnsCreatedWithLocationNormalizedSlugAndDefaultPolicy() throws Exception {
      String slug = uniqueSlug();

      create(admin, "Acme Labs", slug.toUpperCase())
          .andExpect(status().isCreated())
          .andExpect(
              header()
                  .string(
                      HttpHeaders.LOCATION,
                      org.hamcrest.Matchers.startsWith("/api/v1/organizations/")))
          .andExpect(jsonPath("$.slug").value(slug))
          .andExpect(jsonPath("$.bookingPolicy.maxBookingMinutes").value(480))
          .andExpect(jsonPath("$.bookingPolicy.maxAdvanceDays").value(90));
    }

    @Test
    void duplicateSlugIsConflict() throws Exception {
      String slug = uniqueSlug();
      create(admin, "First", slug).andExpect(status().isCreated());

      create(newUser(mockMvc), "Second", slug)
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.code").value("slug-already-taken"));
    }

    @Test
    void invalidSlugIsBadRequest() throws Exception {
      create(admin, "Acme", "-not valid-")
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("invalid-slug"));
    }

    @Test
    void missingNameIsValidationError() throws Exception {
      create(admin, "", uniqueSlug())
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("validation-failed"))
          .andExpect(jsonPath("$.errors[*].field", hasItem("name")));
    }

    @Test
    void requiresAuthentication() throws Exception {
      mockMvc
          .perform(
              post("/api/v1/organizations")
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("{\"name\":\"x\",\"slug\":\"xyz\"}"))
          .andExpect(status().isUnauthorized());
    }
  }

  @Nested
  class Read {

    @Test
    void memberSeesDetails() throws Exception {
      TestUser member = newUser(mockMvc);
      addMember(mockMvc, admin, orgId, member, "MEMBER");

      mockMvc
          .perform(
              get("/api/v1/organizations/{id}", orgId)
                  .header(HttpHeaders.AUTHORIZATION, member.bearer()))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.id").value(orgId.toString()));
    }

    @Test
    void outsiderGetsNotFoundIndistinguishableFromMissingOrganization() throws Exception {
      TestUser outsider = newUser(mockMvc);

      String existing =
          mockMvc
              .perform(
                  get("/api/v1/organizations/{id}", orgId)
                      .header(HttpHeaders.AUTHORIZATION, outsider.bearer()))
              .andExpect(status().isNotFound())
              .andExpect(jsonPath("$.code").value("organization-not-found"))
              .andReturn()
              .getResponse()
              .getContentAsString();
      String missing =
          mockMvc
              .perform(
                  get("/api/v1/organizations/{id}", UUID.randomUUID())
                      .header(HttpHeaders.AUTHORIZATION, outsider.bearer()))
              .andExpect(status().isNotFound())
              .andReturn()
              .getResponse()
              .getContentAsString();

      org.assertj.core.api.Assertions.assertThat((String) JsonPath.read(existing, "$.detail"))
          .isEqualTo(JsonPath.read(missing, "$.detail"));
    }

    @Test
    void listShowsOnlyOwnOrganizationsWithRole() throws Exception {
      TestUser user = newUser(mockMvc);
      UUID own = createOrganization(mockMvc, user);
      addMember(mockMvc, admin, orgId, user, "MANAGER");

      mockMvc
          .perform(get("/api/v1/organizations").header(HttpHeaders.AUTHORIZATION, user.bearer()))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.totalElements").value(2))
          .andExpect(jsonPath("$.content[?(@.id=='%s')].myRole".formatted(own)).value("ADMIN"))
          .andExpect(jsonPath("$.content[?(@.id=='%s')].myRole".formatted(orgId)).value("MANAGER"));
    }

    @Test
    void listIsPaginated() throws Exception {
      TestUser user = newUser(mockMvc);
      createOrganization(mockMvc, user);
      createOrganization(mockMvc, user);
      createOrganization(mockMvc, user);

      mockMvc
          .perform(
              get("/api/v1/organizations?page=1&size=2")
                  .header(HttpHeaders.AUTHORIZATION, user.bearer()))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.content.length()").value(1))
          .andExpect(jsonPath("$.page").value(1))
          .andExpect(jsonPath("$.size").value(2))
          .andExpect(jsonPath("$.totalElements").value(3))
          .andExpect(jsonPath("$.totalPages").value(2));
    }

    @Test
    void oversizedPageIsRejected() throws Exception {
      mockMvc
          .perform(
              get("/api/v1/organizations?size=1000")
                  .header(HttpHeaders.AUTHORIZATION, admin.bearer()))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("validation-failed"))
          .andExpect(jsonPath("$.errors[0].field").value("size"));
    }

    @Test
    void malformedIdIsBadRequest() throws Exception {
      mockMvc
          .perform(
              get("/api/v1/organizations/not-a-uuid")
                  .header(HttpHeaders.AUTHORIZATION, admin.bearer()))
          .andExpect(status().isBadRequest());
    }
  }

  @Nested
  class BookingPolicy {

    @Test
    void adminReplacesPolicy() throws Exception {
      putPolicy(admin, orgId, POLICY)
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.maxBookingMinutes").value(120))
          .andExpect(jsonPath("$.cancellationNoticeMinutes").value(240));

      mockMvc
          .perform(
              get("/api/v1/organizations/{id}", orgId)
                  .header(HttpHeaders.AUTHORIZATION, admin.bearer()))
          .andExpect(jsonPath("$.bookingPolicy.minNoticeMinutes").value(30));
    }

    @Test
    void managerIsForbidden() throws Exception {
      TestUser manager = newUser(mockMvc);
      addMember(mockMvc, admin, orgId, manager, "MANAGER");

      putPolicy(manager, orgId, POLICY)
          .andExpect(status().isForbidden())
          .andExpect(jsonPath("$.code").value("insufficient-role"));
    }

    @Test
    void outsiderGetsNotFound() throws Exception {
      putPolicy(newUser(mockMvc), orgId, POLICY).andExpect(status().isNotFound());
    }

    @Test
    void outOfRangeValuesAreRejected() throws Exception {
      putPolicy(
              admin,
              orgId,
              """
              {"maxBookingMinutes":5,"minNoticeMinutes":0,"maxAdvanceDays":0,
               "cancellationNoticeMinutes":0}
              """)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("validation-failed"))
          .andExpect(jsonPath("$.errors[*].field", hasItem("maxBookingMinutes")))
          .andExpect(jsonPath("$.errors[*].field", hasItem("maxAdvanceDays")));
    }

    @Test
    void missingFieldsAreRejected() throws Exception {
      putPolicy(admin, orgId, "{}")
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.errors.length()").value(4));
    }
  }
}

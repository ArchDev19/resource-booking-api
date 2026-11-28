package dev.portfolio.resourcebooking.resource.api;

import static dev.portfolio.resourcebooking.support.OrganizationTestSupport.addMember;
import static dev.portfolio.resourcebooking.support.OrganizationTestSupport.createOrganization;
import static dev.portfolio.resourcebooking.support.OrganizationTestSupport.newUser;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import dev.portfolio.resourcebooking.IntegrationTest;
import dev.portfolio.resourcebooking.support.OrganizationTestSupport.TestUser;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@IntegrationTest
class ResourceApiIT {

  @Autowired MockMvc mockMvc;

  TestUser admin;
  TestUser manager;
  TestUser member;
  UUID orgId;

  @BeforeEach
  void setUp() throws Exception {
    admin = newUser(mockMvc);
    manager = newUser(mockMvc);
    member = newUser(mockMvc);
    orgId = createOrganization(mockMvc, admin);
    addMember(mockMvc, admin, orgId, manager, "MANAGER");
    addMember(mockMvc, admin, orgId, member, "MEMBER");
  }

  private static String body(String name, String type, Integer capacity, boolean approval) {
    return """
    {"name":"%s","type":"%s","location":"HQ","capacity":%s,"requiresApproval":%s}
    """
        .formatted(name, type, capacity, approval);
  }

  private String path(UUID org) {
    return "/api/v1/organizations/" + org + "/resources";
  }

  private ResultActions perform(MockHttpServletRequestBuilder request, TestUser user)
      throws Exception {
    return mockMvc.perform(
        request
            .header(HttpHeaders.AUTHORIZATION, user.bearer())
            .contentType(MediaType.APPLICATION_JSON));
  }

  private ResultActions create(TestUser user, String json) throws Exception {
    return perform(post(path(orgId)).content(json), user);
  }

  private UUID createResource(String name, String type, Integer capacity, boolean approval)
      throws Exception {
    String response =
        create(manager, body(name, type, capacity, approval))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return UUID.fromString(JsonPath.read(response, "$.id"));
  }

  private ResultActions list(TestUser user, String query) throws Exception {
    return perform(get(path(orgId) + query), user);
  }

  @Nested
  class Creating {

    @Test
    void managerCreatesWithLocationAndInitialETag() throws Exception {
      create(manager, body("Orion", "ROOM", 8, false))
          .andExpect(status().isCreated())
          .andExpect(header().string(HttpHeaders.LOCATION, startsWith(path(orgId) + "/")))
          .andExpect(header().string(HttpHeaders.ETAG, "\"0\""))
          .andExpect(jsonPath("$.name").value("Orion"))
          .andExpect(jsonPath("$.archived").value(false));
    }

    @Test
    void plainMemberIsForbidden() throws Exception {
      create(member, body("Orion", "ROOM", 8, false))
          .andExpect(status().isForbidden())
          .andExpect(jsonPath("$.code").value("insufficient-role"));
    }

    @Test
    void outsiderGetsNotFound() throws Exception {
      create(newUser(mockMvc), body("Orion", "ROOM", 8, false)).andExpect(status().isNotFound());
    }

    @Test
    void nameIsUniqueCaseInsensitivelyAmongActiveResources() throws Exception {
      createResource("Orion", "ROOM", 8, false);

      create(manager, body("ORION", "ROOM", 4, false))
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.code").value("resource-name-taken"));
    }

    @Test
    void archivedNameCanBeReused() throws Exception {
      UUID old = createResource("Orion", "ROOM", 8, false);
      perform(delete(path(orgId) + "/" + old), manager).andExpect(status().isNoContent());

      create(manager, body("Orion", "ROOM", 8, false)).andExpect(status().isCreated());
    }

    @Test
    void sameNameInAnotherOrganizationIsFine() throws Exception {
      createResource("Orion", "ROOM", 8, false);
      UUID otherOrg = createOrganization(mockMvc, admin);

      perform(post(path(otherOrg)).content(body("Orion", "ROOM", 8, false)), admin)
          .andExpect(status().isCreated());
    }

    @Test
    void invalidInputIsRejected() throws Exception {
      create(manager, body("", "ROOM", 0, false))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("validation-failed"))
          .andExpect(jsonPath("$.errors.length()").value(2));
    }

    @Test
    void concurrentCreationWithTheSameNameYieldsOneResource() throws Exception {
      int threads = 6;
      CountDownLatch start = new CountDownLatch(1);
      List<Integer> statuses = new ArrayList<>();
      try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
        List<Future<Integer>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
          futures.add(
              pool.submit(() -> {
                start.await();
                return create(manager, body("Race room", "ROOM", 4, false))
                    .andReturn()
                    .getResponse()
                    .getStatus();
              }));
        }
        start.countDown();
        for (Future<Integer> future : futures) {
          statuses.add(future.get());
        }
      }

      assertThat(statuses).containsOnly(201, 409);
      assertThat(statuses).filteredOn(s -> s == 201).hasSize(1);
    }
  }

  @Nested
  class Reading {

    @Test
    void resourceOfAnotherOrganizationIsNotFoundEvenForItsAdmin() throws Exception {
      UUID resource = createResource("Orion", "ROOM", 8, false);
      TestUser otherAdmin = newUser(mockMvc);
      UUID otherOrg = createOrganization(mockMvc, otherAdmin);

      // Valid organization the caller administers + a resource id from a different tenant.
      perform(get(path(otherOrg) + "/" + resource), otherAdmin)
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("resource-not-found"));
    }

    @Test
    void getReturnsETagAndHonorsIfNoneMatch() throws Exception {
      UUID resource = createResource("Orion", "ROOM", 8, false);

      perform(get(path(orgId) + "/" + resource), member)
          .andExpect(status().isOk())
          .andExpect(header().string(HttpHeaders.ETAG, "\"0\""));
      perform(get(path(orgId) + "/" + resource).header(HttpHeaders.IF_NONE_MATCH, "\"0\""), member)
          .andExpect(status().isNotModified());
    }

    @Test
    void filtersCombine() throws Exception {
      createResource("Orion small", "ROOM", 4, false);
      createResource("Orion large", "ROOM", 20, true);
      createResource("Projector", "EQUIPMENT", null, false);

      list(member, "?type=ROOM&minCapacity=10")
          .andExpect(jsonPath("$.content[*].name", contains("Orion large")));
      list(member, "?q=orion&requiresApproval=false")
          .andExpect(jsonPath("$.content[*].name", contains("Orion small")));
      list(member, "?type=EQUIPMENT")
          .andExpect(jsonPath("$.content[*].name", contains("Projector")));
    }

    @Test
    void searchTreatsLikeWildcardsLiterally() throws Exception {
      createResource("Room 100%", "ROOM", 4, false);
      createResource("Room 1000", "ROOM", 4, false);

      perform(get(path(orgId)).param("q", "%"), member)
          .andExpect(jsonPath("$.content[*].name", contains("Room 100%")));
      perform(get(path(orgId)).param("q", "_"), member)
          .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void sortsByWhitelistedFields() throws Exception {
      createResource("B", "ROOM", 10, false);
      createResource("A", "ROOM", 30, false);
      createResource("C", "ROOM", 20, false);

      list(member, "").andExpect(jsonPath("$.content[*].name", contains("A", "B", "C")));
      list(member, "?sort=-capacity")
          .andExpect(jsonPath("$.content[*].name", contains("A", "C", "B")));
    }

    @Test
    void unknownSortFieldIsBadRequest() throws Exception {
      list(member, "?sort=organizationId")
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("invalid-sort"));
    }

    @Test
    void invalidFilterValueIsBadRequest() throws Exception {
      list(member, "?type=SPACESHIP").andExpect(status().isBadRequest());
      list(member, "?minCapacity=0").andExpect(status().isBadRequest());
    }

    @Test
    void archivedResourcesAreHiddenByDefaultAndOnlyManagersCanListThem() throws Exception {
      UUID archived = createResource("Old room", "ROOM", 4, false);
      createResource("New room", "ROOM", 4, false);
      perform(delete(path(orgId) + "/" + archived), manager).andExpect(status().isNoContent());

      list(member, "").andExpect(jsonPath("$.content[*].name", contains("New room")));
      list(member, "?status=ARCHIVED").andExpect(status().isForbidden());
      list(manager, "?status=ARCHIVED")
          .andExpect(jsonPath("$.content[*].name", contains("Old room")));
      list(manager, "?status=ALL").andExpect(jsonPath("$.totalElements").value(2));
    }
  }

  @Nested
  class Updating {

    UUID resource;

    @BeforeEach
    void createOne() throws Exception {
      resource = createResource("Orion", "ROOM", 8, false);
    }

    private ResultActions replace(TestUser user, String ifMatch, String json) throws Exception {
      MockHttpServletRequestBuilder request = put(path(orgId) + "/" + resource).content(json);
      if (ifMatch != null) {
        request.header(HttpHeaders.IF_MATCH, ifMatch);
      }
      return perform(request, user);
    }

    @Test
    void replaceWithCurrentETagSucceedsAndBumpsIt() throws Exception {
      replace(manager, "\"0\"", body("Orion XL", "ROOM", 12, true))
          .andExpect(status().isOk())
          .andExpect(header().string(HttpHeaders.ETAG, "\"1\""))
          .andExpect(jsonPath("$.name").value("Orion XL"))
          .andExpect(jsonPath("$.requiresApproval").value(true));
    }

    @Test
    void lostUpdateIsPrevented() throws Exception {
      // Two managers read version 0; the first write wins, the second is told to re-read.
      replace(manager, "\"0\"", body("Orion A", "ROOM", 8, false)).andExpect(status().isOk());

      replace(admin, "\"0\"", body("Orion B", "ROOM", 8, false))
          .andExpect(status().isPreconditionFailed())
          .andExpect(jsonPath("$.code").value("precondition-failed"));
      perform(get(path(orgId) + "/" + resource), member)
          .andExpect(jsonPath("$.name").value("Orion A"));
    }

    @Test
    void missingIfMatchIsPreconditionRequired() throws Exception {
      replace(manager, null, body("Orion", "ROOM", 8, false))
          .andExpect(status().isPreconditionRequired())
          .andExpect(jsonPath("$.code").value("precondition-required"));
    }

    @Test
    void wildcardIfMatchIsUnconditional() throws Exception {
      replace(manager, "*", body("Orion", "ROOM", 9, false)).andExpect(status().isOk());
    }

    @Test
    void renamingOntoAnotherActiveNameIsConflict() throws Exception {
      createResource("Vega", "ROOM", 8, false);

      replace(manager, "\"0\"", body("vega", "ROOM", 8, false)).andExpect(status().isConflict());
    }

    @Test
    void keepingTheOwnNameIsNotAConflict() throws Exception {
      replace(manager, "\"0\"", body("ORION", "ROOM", 8, false)).andExpect(status().isOk());
    }

    @Test
    void archivedResourceCannotBeEdited() throws Exception {
      perform(delete(path(orgId) + "/" + resource), manager).andExpect(status().isNoContent());

      replace(manager, "*", body("Orion", "ROOM", 8, false))
          .andExpect(status().isUnprocessableContent())
          .andExpect(jsonPath("$.code").value("resource-archived"));
    }

    @Test
    void memberCannotEditOrArchive() throws Exception {
      replace(member, "\"0\"", body("Mine", "ROOM", 8, false)).andExpect(status().isForbidden());
      perform(delete(path(orgId) + "/" + resource), member).andExpect(status().isForbidden());
    }

    @Test
    void archiveIsIdempotent() throws Exception {
      perform(delete(path(orgId) + "/" + resource), manager).andExpect(status().isNoContent());
      MockHttpServletResponse second =
          perform(delete(path(orgId) + "/" + resource), manager).andReturn().getResponse();

      assertThat(second.getStatus()).isEqualTo(204);
    }
  }
}

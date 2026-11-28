package dev.portfolio.resourcebooking.organization.api;

import static dev.portfolio.resourcebooking.support.OrganizationTestSupport.addMember;
import static dev.portfolio.resourcebooking.support.OrganizationTestSupport.createOrganization;
import static dev.portfolio.resourcebooking.support.OrganizationTestSupport.newUser;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

/** Role-based and cross-tenant authorization of the member endpoints. */
@IntegrationTest
class MembershipApiIT {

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

  private ResultActions list(TestUser caller, UUID org) throws Exception {
    return mockMvc.perform(
        get("/api/v1/organizations/{org}/members", org)
            .header(HttpHeaders.AUTHORIZATION, caller.bearer()));
  }

  private ResultActions add(TestUser caller, String email, String role) throws Exception {
    return mockMvc.perform(
        post("/api/v1/organizations/{org}/members", orgId)
            .header(HttpHeaders.AUTHORIZATION, caller.bearer())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"%s\",\"role\":\"%s\"}".formatted(email, role)));
  }

  private ResultActions changeRole(TestUser caller, TestUser target, String role) throws Exception {
    return mockMvc.perform(
        patch("/api/v1/organizations/{org}/members/{user}", orgId, target.id())
            .header(HttpHeaders.AUTHORIZATION, caller.bearer())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"role\":\"%s\"}".formatted(role)));
  }

  private ResultActions remove(TestUser caller, TestUser target) throws Exception {
    return mockMvc.perform(
        delete("/api/v1/organizations/{org}/members/{user}", orgId, target.id())
            .header(HttpHeaders.AUTHORIZATION, caller.bearer()));
  }

  @Nested
  class Listing {

    @Test
    void managerSeesMembersInJoinOrderWithUserData() throws Exception {
      list(manager, orgId)
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.totalElements").value(3))
          .andExpect(jsonPath("$.content[0].userId").value(admin.id().toString()))
          .andExpect(jsonPath("$.content[0].email").value(admin.email()))
          .andExpect(jsonPath("$.content[0].role").value("ADMIN"))
          .andExpect(jsonPath("$.content[1].role").value("MANAGER"))
          .andExpect(jsonPath("$.content[2].role").value("MEMBER"))
          .andExpect(jsonPath("$.content[0].passwordHash").doesNotExist());
    }

    @Test
    void plainMemberIsForbidden() throws Exception {
      list(member, orgId)
          .andExpect(status().isForbidden())
          .andExpect(jsonPath("$.code").value("insufficient-role"));
    }

    @Test
    void adminOfAnotherOrganizationCannotListThisOne() throws Exception {
      TestUser otherAdmin = newUser(mockMvc);
      createOrganization(mockMvc, otherAdmin);

      list(otherAdmin, orgId).andExpect(status().isNotFound());
    }
  }

  @Nested
  class Adding {

    @Test
    void returnsCreatedWithLocation() throws Exception {
      TestUser newcomer = newUser(mockMvc);

      add(admin, newcomer.email().toUpperCase(), "MEMBER")
          .andExpect(status().isCreated())
          .andExpect(
              header()
                  .string(
                      HttpHeaders.LOCATION,
                      "/api/v1/organizations/%s/members/%s".formatted(orgId, newcomer.id())))
          .andExpect(jsonPath("$.email").value(newcomer.email()))
          .andExpect(jsonPath("$.role").value("MEMBER"));
    }

    @Test
    void duplicateIsConflict() throws Exception {
      add(admin, member.email(), "MEMBER")
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.code").value("already-member"));
    }

    @Test
    void unknownEmailIsNotFound() throws Exception {
      add(admin, "nobody-" + UUID.randomUUID() + "@example.test", "MEMBER")
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("user-not-found"));
    }

    @Test
    void managerCannotAddMembers() throws Exception {
      add(manager, newUser(mockMvc).email(), "MEMBER").andExpect(status().isForbidden());
    }

    @Test
    void unknownRoleIsBadRequest() throws Exception {
      add(admin, newUser(mockMvc).email(), "OWNER").andExpect(status().isBadRequest());
    }
  }

  @Nested
  class Roles {

    @Test
    void adminPromotesMemberAndTheNewRoleAppliesImmediately() throws Exception {
      list(member, orgId).andExpect(status().isForbidden());

      changeRole(admin, member, "MANAGER")
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.role").value("MANAGER"));

      // Same access token as before: roles are not in the JWT, so no re-login is needed.
      list(member, orgId).andExpect(status().isOk());
    }

    @Test
    void soleAdminCannotDemoteThemselves() throws Exception {
      changeRole(admin, admin, "MEMBER")
          .andExpect(status().isUnprocessableContent())
          .andExpect(jsonPath("$.code").value("last-admin"));
    }

    @Test
    void adminCanStepDownOnceAnotherAdminExists() throws Exception {
      changeRole(admin, manager, "ADMIN").andExpect(status().isOk());

      changeRole(admin, admin, "MEMBER").andExpect(status().isOk());
    }

    @Test
    void managerCannotChangeRoles() throws Exception {
      changeRole(manager, member, "MANAGER").andExpect(status().isForbidden());
    }

    @Test
    void unknownTargetIsNotFound() throws Exception {
      changeRole(admin, newUser(mockMvc), "MANAGER")
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("member-not-found"));
    }
  }

  @Nested
  class Removing {

    @Test
    void removedMemberLosesAccessImmediately() throws Exception {
      remove(admin, member).andExpect(status().isNoContent());

      mockMvc
          .perform(
              get("/api/v1/organizations/{id}", orgId)
                  .header(HttpHeaders.AUTHORIZATION, member.bearer()))
          .andExpect(status().isNotFound());
    }

    @Test
    void memberCanLeave() throws Exception {
      remove(member, member).andExpect(status().isNoContent());
    }

    @Test
    void memberCannotRemoveOthers() throws Exception {
      remove(member, manager).andExpect(status().isForbidden());
    }

    @Test
    void soleAdminCannotLeave() throws Exception {
      remove(admin, admin)
          .andExpect(status().isUnprocessableContent())
          .andExpect(jsonPath("$.code").value("last-admin"));
    }
  }
}

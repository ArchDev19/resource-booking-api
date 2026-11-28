package dev.portfolio.resourcebooking.booking.api;

import static dev.portfolio.resourcebooking.support.OrganizationTestSupport.addMember;
import static dev.portfolio.resourcebooking.support.OrganizationTestSupport.createOrganization;
import static dev.portfolio.resourcebooking.support.OrganizationTestSupport.newUser;
import static dev.portfolio.resourcebooking.support.ResourceTestSupport.createResource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.portfolio.resourcebooking.IntegrationTest;
import dev.portfolio.resourcebooking.support.OrganizationTestSupport.TestUser;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

@IntegrationTest
class AvailabilityApiIT {

  private static final Instant DAY =
      Instant.now().truncatedTo(ChronoUnit.DAYS).plus(1, ChronoUnit.DAYS);

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;

  TestUser admin;
  TestUser member;
  TestUser colleague;
  UUID orgId;
  UUID room;

  @BeforeEach
  void setUp() throws Exception {
    admin = newUser(mockMvc);
    member = newUser(mockMvc);
    colleague = newUser(mockMvc);
    orgId = createOrganization(mockMvc, admin);
    addMember(mockMvc, admin, orgId, member, "MEMBER");
    addMember(mockMvc, admin, orgId, colleague, "MEMBER");
    room = createResource(mockMvc, admin, orgId, false);
  }

  private static String at(int hour) {
    return DAY.plus(hour, ChronoUnit.HOURS).toString();
  }

  private void book(TestUser user, int startHour, int endHour) throws Exception {
    mockMvc
        .perform(
            post("/api/v1/organizations/{o}/bookings", orgId)
                .header(HttpHeaders.AUTHORIZATION, user.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"resourceId":"%s","start":"%s","end":"%s"}
                    """
                        .formatted(room, at(startHour), at(endHour))))
        .andExpect(status().isCreated());
  }

  private ResultActions availability(TestUser user, UUID resource, String from, String to)
      throws Exception {
    return mockMvc.perform(
        get("/api/v1/organizations/{o}/resources/{r}/availability", orgId, resource)
            .param("from", from)
            .param("to", to)
            .header(HttpHeaders.AUTHORIZATION, user.bearer()));
  }

  @Test
  void showsBusyAndFreeTimeWithoutRevealingWhoBooked() throws Exception {
    book(member, 10, 11);
    book(member, 14, 15);

    availability(colleague, room, at(9), at(17))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.busy[*].start", contains(at(10), at(14))))
        .andExpect(jsonPath("$.busy[0].status").value("CONFIRMED"))
        .andExpect(jsonPath("$.busy[0].bookedBy").doesNotExist())
        .andExpect(jsonPath("$.free[*].start", contains(at(9), at(11), at(15))))
        .andExpect(jsonPath("$.free[*].end", contains(at(10), at(14), at(17))));
  }

  @Test
  void minDurationFindsLongEnoughGaps() throws Exception {
    book(member, 10, 11);

    mockMvc
        .perform(
            get("/api/v1/organizations/{o}/resources/{r}/availability", orgId, room)
                .param("from", at(9))
                .param("to", at(12))
                .param("minDuration", "61")
                .header(HttpHeaders.AUTHORIZATION, colleague.bearer()))
        .andExpect(jsonPath("$.free.length()").value(0));
  }

  @Test
  void windowIsBoundedAndValidated() throws Exception {
    availability(member, room, at(0), DAY.plus(40, ChronoUnit.DAYS).toString())
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("availability-window-too-large"));
    availability(member, room, at(12), at(9))
        .andExpect(jsonPath("$.code").value("invalid-time-slot"));
    mockMvc
        .perform(
            get("/api/v1/organizations/{o}/resources/{r}/availability", orgId, room)
                .header(HttpHeaders.AUTHORIZATION, member.bearer()))
        .andExpect(status().isBadRequest());
  }

  @Test
  void resourceOfAnotherOrganizationIsNotFound() throws Exception {
    TestUser foreignAdmin = newUser(mockMvc);
    UUID foreignOrg = createOrganization(mockMvc, foreignAdmin);
    UUID foreignRoom = createResource(mockMvc, foreignAdmin, foreignOrg, false);

    availability(member, foreignRoom, at(9), at(17)).andExpect(status().isNotFound());
  }

  /** The availability query is written so the exclusion constraint's GiST index can serve it. */
  @Test
  @Transactional
  void availabilityQueryCanUseTheExclusionConstraintIndex() {
    jdbc.execute("SET LOCAL enable_seqscan = off");
    List<String> plan =
        jdbc.queryForList(
            """
            EXPLAIN SELECT * FROM booking
            WHERE organization_id = ? AND resource_id = ?
              AND status IN ('PENDING', 'CONFIRMED')
              AND tstzrange(starts_at, ends_at, '[)')
                  && tstzrange(CAST(? AS timestamptz), CAST(? AS timestamptz), '[)')
            """,
            String.class,
            orgId,
            room,
            java.sql.Timestamp.from(DAY),
            java.sql.Timestamp.from(DAY.plus(1, ChronoUnit.DAYS)));

    assertThat(String.join("\n", plan)).contains("ex_booking_no_overlap");
  }
}

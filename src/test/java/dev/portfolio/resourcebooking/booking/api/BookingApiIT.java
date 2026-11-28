package dev.portfolio.resourcebooking.booking.api;

import static dev.portfolio.resourcebooking.support.OrganizationTestSupport.addMember;
import static dev.portfolio.resourcebooking.support.OrganizationTestSupport.createOrganization;
import static dev.portfolio.resourcebooking.support.OrganizationTestSupport.newUser;
import static dev.portfolio.resourcebooking.support.ResourceTestSupport.createResource;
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
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** The booking lifecycle end to end over HTTP, against PostgreSQL's exclusion constraint. */
@IntegrationTest
class BookingApiIT {

  /** Tomorrow at 00:00 UTC; tests book whole hours relative to it. */
  private static final Instant DAY =
      Instant.now().truncatedTo(ChronoUnit.DAYS).plus(1, ChronoUnit.DAYS);

  @Autowired MockMvc mockMvc;

  TestUser admin;
  TestUser manager;
  TestUser member;
  TestUser otherMember;
  UUID orgId;
  UUID room;

  @BeforeEach
  void setUp() throws Exception {
    admin = newUser(mockMvc);
    manager = newUser(mockMvc);
    member = newUser(mockMvc);
    otherMember = newUser(mockMvc);
    orgId = createOrganization(mockMvc, admin);
    addMember(mockMvc, admin, orgId, manager, "MANAGER");
    addMember(mockMvc, admin, orgId, member, "MEMBER");
    addMember(mockMvc, admin, orgId, otherMember, "MEMBER");
    room = createResource(mockMvc, manager, orgId, false);
  }

  private static String at(int hour, int minute) {
    return DAY.plus(hour, ChronoUnit.HOURS).plus(minute, ChronoUnit.MINUTES).toString();
  }

  private String bookings() {
    return "/api/v1/organizations/" + orgId + "/bookings";
  }

  private ResultActions book(TestUser user, UUID resource, String start, String end)
      throws Exception {
    return mockMvc.perform(
        post(bookings())
            .header(HttpHeaders.AUTHORIZATION, user.bearer())
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                """
                {"resourceId":"%s","start":"%s","end":"%s","purpose":"Planning"}
                """
                    .formatted(resource, start, end)));
  }

  private String bookId(TestUser user, UUID resource, String start, String end) throws Exception {
    String body =
        book(user, resource, start, end)
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return JsonPath.read(body, "$.id");
  }

  private ResultActions action(TestUser user, String bookingId, String action) throws Exception {
    return mockMvc.perform(
        post(bookings() + "/" + bookingId + "/" + action)
            .header(HttpHeaders.AUTHORIZATION, user.bearer()));
  }

  @Nested
  class Booking {

    @Test
    void confirmedImmediatelyWithLocation() throws Exception {
      book(member, room, at(9, 0), at(10, 0))
          .andExpect(status().isCreated())
          .andExpect(header().string(HttpHeaders.LOCATION, startsWith(bookings() + "/")))
          .andExpect(jsonPath("$.status").value("CONFIRMED"))
          .andExpect(jsonPath("$.start").value(at(9, 0)))
          .andExpect(jsonPath("$.bookedBy").value(member.id().toString()));
    }

    @Test
    void acceptsOffsetsAndStoresUtc() throws Exception {
      String startPlusTwo =
          DAY.plus(9, ChronoUnit.HOURS).atOffset(java.time.ZoneOffset.ofHours(2)).toString();
      String endPlusTwo =
          DAY.plus(10, ChronoUnit.HOURS).atOffset(java.time.ZoneOffset.ofHours(2)).toString();

      book(member, room, startPlusTwo, endPlusTwo)
          .andExpect(status().isCreated())
          .andExpect(jsonPath("$.start").value(at(9, 0)));
    }

    @Test
    void overlappingBookingIsConflict() throws Exception {
      bookId(member, room, at(9, 0), at(10, 0));

      book(otherMember, room, at(9, 30), at(10, 30))
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.code").value("slot-unavailable"));
      book(otherMember, room, at(8, 0), at(12, 0)).andExpect(status().isConflict());
    }

    @Test
    void adjacentBookingsDoNotOverlap() throws Exception {
      bookId(member, room, at(9, 0), at(10, 0));

      book(otherMember, room, at(10, 0), at(11, 0)).andExpect(status().isCreated());
      book(otherMember, room, at(8, 0), at(9, 0)).andExpect(status().isCreated());
    }

    @Test
    void sameTimeOnAnotherResourceIsFine() throws Exception {
      UUID otherRoom = createResource(mockMvc, manager, orgId, false);
      bookId(member, room, at(9, 0), at(10, 0));

      book(otherMember, otherRoom, at(9, 0), at(10, 0)).andExpect(status().isCreated());
    }

    @Test
    void policyViolationsAreUnprocessable() throws Exception {
      book(member, room, at(9, 0), at(18, 0)) // default max is 8 h
          .andExpect(status().isUnprocessableContent())
          .andExpect(jsonPath("$.code").value("booking-too-long"));
      book(member, room, "2020-01-01T09:00:00Z", "2020-01-01T10:00:00Z")
          .andExpect(jsonPath("$.code").value("booking-in-the-past"));
      String farAway = DAY.plus(200, ChronoUnit.DAYS).toString();
      String farAwayEnd = DAY.plus(200, ChronoUnit.DAYS).plus(1, ChronoUnit.HOURS).toString();
      book(member, room, farAway, farAwayEnd)
          .andExpect(jsonPath("$.code").value("too-far-in-advance"));
    }

    @Test
    void invalidSlotsAreRejected() throws Exception {
      book(member, room, at(10, 0), at(9, 0))
          .andExpect(status().isUnprocessableContent())
          .andExpect(jsonPath("$.code").value("invalid-time-slot"));
      book(member, room, DAY.plusSeconds(30).toString(), at(1, 0))
          .andExpect(jsonPath("$.code").value("invalid-time-slot"));
    }

    @Test
    void missingFieldsAreValidationErrors() throws Exception {
      mockMvc
          .perform(
              post(bookings())
                  .header(HttpHeaders.AUTHORIZATION, member.bearer())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("{}"))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.errors.length()").value(3));
    }

    @Test
    void archivedResourceCannotBeBooked() throws Exception {
      mockMvc
          .perform(
              delete("/api/v1/organizations/{o}/resources/{r}", orgId, room)
                  .header(HttpHeaders.AUTHORIZATION, manager.bearer()))
          .andExpect(status().isNoContent());

      book(member, room, at(9, 0), at(10, 0))
          .andExpect(status().isUnprocessableContent())
          .andExpect(jsonPath("$.code").value("resource-archived"));
    }

    @Test
    void resourceOfAnotherOrganizationCannotBeBooked() throws Exception {
      TestUser foreignAdmin = newUser(mockMvc);
      UUID foreignOrg = createOrganization(mockMvc, foreignAdmin);
      UUID foreignRoom = createResource(mockMvc, foreignAdmin, foreignOrg, false);

      book(member, foreignRoom, at(9, 0), at(10, 0))
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("resource-not-found"));
    }

    @Test
    void outsiderCannotBook() throws Exception {
      book(newUser(mockMvc), room, at(9, 0), at(10, 0)).andExpect(status().isNotFound());
    }
  }

  @Nested
  class Approval {

    UUID approvalRoom;

    @BeforeEach
    void createApprovalRoom() throws Exception {
      approvalRoom = createResource(mockMvc, manager, orgId, true);
    }

    @Test
    void pendingRequestHoldsTheSlotUntilRejected() throws Exception {
      String pending = bookId(member, approvalRoom, at(9, 0), at(10, 0));

      book(otherMember, approvalRoom, at(9, 0), at(10, 0)).andExpect(status().isConflict());

      mockMvc
          .perform(
              post(bookings() + "/" + pending + "/reject")
                  .header(HttpHeaders.AUTHORIZATION, manager.bearer())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("{\"note\":\"Reserved for maintenance\"}"))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.status").value("REJECTED"))
          .andExpect(jsonPath("$.decisionNote").value("Reserved for maintenance"))
          .andExpect(jsonPath("$.decidedBy").value(manager.id().toString()));

      book(otherMember, approvalRoom, at(9, 0), at(10, 0)).andExpect(status().isCreated());
    }

    @Test
    void managerApproves() throws Exception {
      String pending = bookId(member, approvalRoom, at(9, 0), at(10, 0));

      action(manager, pending, "approve")
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.status").value("CONFIRMED"));
      action(manager, pending, "approve")
          .andExpect(status().isUnprocessableContent())
          .andExpect(jsonPath("$.code").value("invalid-status-transition"));
    }

    @Test
    void memberCannotApprove() throws Exception {
      String pending = bookId(member, approvalRoom, at(9, 0), at(10, 0));

      action(member, pending, "approve").andExpect(status().isForbidden());
    }

    @Test
    void managersOwnBookingIsConfirmedDirectly() throws Exception {
      book(manager, approvalRoom, at(9, 0), at(10, 0))
          .andExpect(jsonPath("$.status").value("CONFIRMED"));
    }

    @Test
    void rejectWithoutBodyIsAllowed() throws Exception {
      String pending = bookId(member, approvalRoom, at(9, 0), at(10, 0));

      action(manager, pending, "reject")
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.decisionNote").doesNotExist());
    }
  }

  @Nested
  class Cancellation {

    @Test
    void ownerCancelsAndTheSlotIsFreed() throws Exception {
      String booking = bookId(member, room, at(9, 0), at(10, 0));

      action(member, booking, "cancel")
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.status").value("CANCELLED"))
          .andExpect(jsonPath("$.cancelledBy").value(member.id().toString()));
      book(otherMember, room, at(9, 0), at(10, 0)).andExpect(status().isCreated());
    }

    @Test
    void ownerCannotCancelInsideTheCancellationWindowButAManagerCan() throws Exception {
      mockMvc
          .perform(
              put("/api/v1/organizations/{o}/booking-policy", orgId)
                  .header(HttpHeaders.AUTHORIZATION, admin.bearer())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(
                      """
                      {"maxBookingMinutes":480,"minNoticeMinutes":0,"maxAdvanceDays":90,
                       "cancellationNoticeMinutes":10080}
                      """))
          .andExpect(status().isOk());
      String booking = bookId(member, room, at(9, 0), at(10, 0));

      action(member, booking, "cancel")
          .andExpect(status().isUnprocessableContent())
          .andExpect(jsonPath("$.code").value("cancellation-window-closed"));
      action(manager, booking, "cancel").andExpect(status().isOk());
    }

    @Test
    void otherMemberCannotCancelOrEvenSeeTheBooking() throws Exception {
      String booking = bookId(member, room, at(9, 0), at(10, 0));

      action(otherMember, booking, "cancel")
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("booking-not-found"));
      mockMvc
          .perform(
              get(bookings() + "/" + booking)
                  .header(HttpHeaders.AUTHORIZATION, otherMember.bearer()))
          .andExpect(status().isNotFound());
    }
  }

  @Nested
  class Searching {

    @Test
    void membersSeeOnlyTheirOwnBookingsManagersSeeAll() throws Exception {
      bookId(member, room, at(9, 0), at(10, 0));
      bookId(otherMember, room, at(11, 0), at(12, 0));

      mockMvc
          .perform(
              get(bookings() + "?bookedBy=" + otherMember.id())
                  .header(HttpHeaders.AUTHORIZATION, member.bearer()))
          .andExpect(jsonPath("$.totalElements").value(1))
          .andExpect(jsonPath("$.content[0].bookedBy").value(member.id().toString()));
      mockMvc
          .perform(get(bookings()).header(HttpHeaders.AUTHORIZATION, manager.bearer()))
          .andExpect(jsonPath("$.totalElements").value(2))
          .andExpect(jsonPath("$.content[*].start", contains(at(9, 0), at(11, 0))));
    }

    @Test
    void timeWindowSelectsOverlappingBookings() throws Exception {
      bookId(member, room, at(9, 0), at(11, 0));
      bookId(member, room, at(13, 0), at(14, 0));

      mockMvc
          .perform(
              get(bookings())
                  .param("from", at(10, 0))
                  .param("to", at(12, 0))
                  .header(HttpHeaders.AUTHORIZATION, manager.bearer()))
          .andExpect(jsonPath("$.content[*].start", contains(at(9, 0))));
    }

    @Test
    void filtersByStatusAndResource() throws Exception {
      String cancelled = bookId(member, room, at(9, 0), at(10, 0));
      action(member, cancelled, "cancel").andExpect(status().isOk());
      bookId(member, room, at(9, 0), at(10, 0));

      mockMvc
          .perform(
              get(bookings())
                  .param("status", "CANCELLED")
                  .param("resourceId", room.toString())
                  .header(HttpHeaders.AUTHORIZATION, member.bearer()))
          .andExpect(jsonPath("$.totalElements").value(1))
          .andExpect(jsonPath("$.content[0].id").value(cancelled));
    }

    @Test
    void invertedWindowIsBadRequest() throws Exception {
      mockMvc
          .perform(
              get(bookings())
                  .param("from", at(12, 0))
                  .param("to", at(10, 0))
                  .header(HttpHeaders.AUTHORIZATION, member.bearer()))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("invalid-time-range"));
    }
  }
}

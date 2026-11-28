package dev.portfolio.resourcebooking.audit;

import static dev.portfolio.resourcebooking.support.OrganizationTestSupport.addMember;
import static dev.portfolio.resourcebooking.support.OrganizationTestSupport.createOrganization;
import static dev.portfolio.resourcebooking.support.OrganizationTestSupport.newUser;
import static dev.portfolio.resourcebooking.support.ResourceTestSupport.createResource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import dev.portfolio.resourcebooking.IntegrationTest;
import dev.portfolio.resourcebooking.shared.audit.AuditEvent;
import dev.portfolio.resourcebooking.support.OrganizationTestSupport.TestUser;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
class AuditTrailIT {

  private static final Instant DAY =
      Instant.now().truncatedTo(ChronoUnit.DAYS).plus(1, ChronoUnit.DAYS);

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired ApplicationEventPublisher publisher;
  @Autowired TransactionTemplate transactions;

  TestUser admin;
  TestUser member;
  UUID orgId;

  @BeforeEach
  void setUp() throws Exception {
    admin = newUser(mockMvc);
    member = newUser(mockMvc);
    orgId = createOrganization(mockMvc, admin);
    addMember(mockMvc, admin, orgId, member, "MEMBER");
  }

  private ResultActions audit(TestUser user, String query) throws Exception {
    return mockMvc.perform(
        get("/api/v1/organizations/" + orgId + "/audit-events" + query)
            .header(HttpHeaders.AUTHORIZATION, user.bearer()));
  }

  private String book(UUID resource, String requestId) throws Exception {
    String body =
        mockMvc
            .perform(
                post("/api/v1/organizations/{o}/bookings", orgId)
                    .header(HttpHeaders.AUTHORIZATION, member.bearer())
                    .header("X-Request-Id", requestId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {"resourceId":"%s","start":"%s","end":"%s"}
                        """
                            .formatted(
                                resource,
                                DAY.plus(9, ChronoUnit.HOURS),
                                DAY.plus(10, ChronoUnit.HOURS))))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return JsonPath.read(body, "$.id");
  }

  @Test
  void everyChangeIsRecordedNewestFirst() throws Exception {
    UUID resource = createResource(mockMvc, admin, orgId, true);
    String booking = book(resource, "trace-123");
    mockMvc
        .perform(
            post("/api/v1/organizations/{o}/bookings/{b}/approve", orgId, booking)
                .header(HttpHeaders.AUTHORIZATION, admin.bearer()))
        .andExpect(status().isOk());

    audit(admin, "")
        .andExpect(status().isOk())
        .andExpect(
            jsonPath(
                "$.content[*].action",
                contains(
                    "booking.approved",
                    "booking.created",
                    "resource.created",
                    "member.added",
                    "organization.created")))
        .andExpect(jsonPath("$.content[0].actorId").value(admin.id().toString()))
        .andExpect(jsonPath("$.content[0].details.status").value("CONFIRMED"))
        .andExpect(jsonPath("$.content[1].details.status").value("PENDING"))
        .andExpect(jsonPath("$.content[1].requestId").value("trace-123"))
        .andExpect(jsonPath("$.content[3].details.role").value("MEMBER"));
  }

  @Test
  void historyOfOneEntity() throws Exception {
    UUID resource = createResource(mockMvc, admin, orgId, false);
    String booking = book(resource, "trace-456");
    mockMvc
        .perform(
            post("/api/v1/organizations/{o}/bookings/{b}/cancel", orgId, booking)
                .header(HttpHeaders.AUTHORIZATION, member.bearer()))
        .andExpect(status().isOk());

    audit(admin, "?entityType=booking&entityId=" + booking)
        .andExpect(jsonPath("$.totalElements").value(2))
        .andExpect(
            jsonPath("$.content[*].action", contains("booking.cancelled", "booking.created")))
        .andExpect(jsonPath("$.content[0].actorId").value(member.id().toString()));
    audit(admin, "?action=member.added&actorId=" + admin.id())
        .andExpect(jsonPath("$.totalElements").value(1));
  }

  @Test
  void failedRequestsLeaveNoTrace() throws Exception {
    UUID resource = createResource(mockMvc, admin, orgId, false);
    book(resource, "first");
    mockMvc
        .perform(
            post("/api/v1/organizations/{o}/bookings", orgId)
                .header(HttpHeaders.AUTHORIZATION, admin.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"resourceId":"%s","start":"%s","end":"%s"}
                    """
                        .formatted(
                            resource,
                            DAY.plus(9, ChronoUnit.HOURS),
                            DAY.plus(10, ChronoUnit.HOURS))))
        .andExpect(status().isConflict());

    audit(admin, "?action=booking.created").andExpect(jsonPath("$.totalElements").value(1));
  }

  @Test
  void onlyAdminsCanReadTheTrail() throws Exception {
    audit(member, "").andExpect(status().isForbidden());
    audit(newUser(mockMvc), "").andExpect(status().isNotFound());
  }

  @Test
  void auditRowsAreAppendOnly() {
    assertThatThrownBy(() ->
            jdbc.update("UPDATE audit_event SET action = 'x.y' WHERE organization_id = ?", orgId))
        .rootCause()
        .hasMessageContaining("append-only");
    assertThatThrownBy(
            () -> jdbc.update("DELETE FROM audit_event WHERE organization_id = ?", orgId))
        .rootCause()
        .hasMessageContaining("append-only");
    assertThatThrownBy(() -> jdbc.execute("TRUNCATE audit_event"))
        .rootCause()
        .hasMessageContaining("append-only");
  }

  @Test
  void auditRowRollsBackWithTheChange() {
    UUID marker = UUID.randomUUID();

    transactions.executeWithoutResult(status -> {
      publisher.publishEvent(AuditEvent.of(orgId, admin.id(), "test.rolled-back", "test", marker));
      status.setRollbackOnly();
    });

    Integer rows =
        jdbc.queryForObject(
            "SELECT count(*) FROM audit_event WHERE entity_id = ?", Integer.class, marker);
    assertThat(rows).isZero();
  }

  @Test
  void publishingOutsideATransactionFailsLoudly() {
    assertThatThrownBy(() ->
            publisher.publishEvent(
                AuditEvent.of(orgId, admin.id(), "test.untransactional", "test", orgId)))
        .isInstanceOf(IllegalTransactionStateException.class);
  }
}

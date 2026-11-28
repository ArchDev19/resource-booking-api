package dev.portfolio.resourcebooking.booking;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.portfolio.resourcebooking.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The database rules on their own, with plain SQL that bypasses the application entirely. If a
 * future bug (or a manual script) skipped the service layer, these rules would still hold.
 */
@IntegrationTest
class BookingSchemaIT {

  @Autowired JdbcTemplate jdbc;

  UUID org;
  UUID otherOrg;
  UUID user;
  UUID resource;

  @BeforeEach
  void setUp() {
    user = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO user_account VALUES (?, ?, 'x', 'Schema', now(), 0)",
        user,
        "schema-" + user + "@example.test");
    org = insertOrganization();
    otherOrg = insertOrganization();
    resource = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO bookable_resource (id, organization_id, name, type, requires_approval,
                                       created_at, updated_at, version)
        VALUES (?, ?, ?, 'ROOM', false, now(), now(), 0)
        """,
        resource,
        org,
        "Room " + resource);
  }

  private UUID insertOrganization() {
    UUID id = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO organization (id, name, slug, max_booking_minutes, min_notice_minutes,
                                  max_advance_days, cancellation_notice_minutes, created_at, version)
        VALUES (?, 'Schema', ?, 480, 0, 90, 60, now(), 0)
        """,
        id,
        "schema-" + id.toString().substring(0, 8));
    return id;
  }

  private void insertBooking(UUID organization, String start, String end, String status) {
    jdbc.update(
        """
        INSERT INTO booking (id, organization_id, resource_id, booked_by, starts_at, ends_at,
                             status, created_at, updated_at, version)
        VALUES (gen_random_uuid(), ?, ?, ?, ?::timestamptz, ?::timestamptz, ?, now(), now(), 0)
        """,
        organization,
        resource,
        user,
        start,
        end,
        status);
  }

  @Test
  void exclusionConstraintRejectsOverlapOfActiveBookings() {
    insertBooking(org, "2030-01-01T09:00Z", "2030-01-01T10:00Z", "CONFIRMED");

    assertThatThrownBy(
            () -> insertBooking(org, "2030-01-01T09:59Z", "2030-01-01T11:00Z", "PENDING"))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("ex_booking_no_overlap");
  }

  @Test
  void inactiveBookingsDoNotHoldTheSlot() {
    insertBooking(org, "2030-01-01T09:00Z", "2030-01-01T10:00Z", "CANCELLED");
    insertBooking(org, "2030-01-01T09:00Z", "2030-01-01T10:00Z", "REJECTED");

    assertThatCode(() -> insertBooking(org, "2030-01-01T09:00Z", "2030-01-01T10:00Z", "CONFIRMED"))
        .doesNotThrowAnyException();
  }

  @Test
  void rangesAreHalfOpen() {
    insertBooking(org, "2030-01-01T09:00Z", "2030-01-01T10:00Z", "CONFIRMED");

    assertThatCode(() -> insertBooking(org, "2030-01-01T10:00Z", "2030-01-01T11:00Z", "CONFIRMED"))
        .doesNotThrowAnyException();
  }

  @Test
  void bookingCannotPointToAResourceOfAnotherTenant() {
    assertThatThrownBy(
            () -> insertBooking(otherOrg, "2030-01-01T09:00Z", "2030-01-01T10:00Z", "CONFIRMED"))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("fk_booking_resource_same_organization");
  }

  @Test
  void endMustBeAfterStart() {
    assertThatThrownBy(
            () -> insertBooking(org, "2030-01-01T10:00Z", "2030-01-01T10:00Z", "CONFIRMED"))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("ck_booking_period");
  }
}

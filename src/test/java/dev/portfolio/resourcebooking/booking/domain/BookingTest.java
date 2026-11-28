package dev.portfolio.resourcebooking.booking.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** The booking lifecycle and policy rules, in plain Java: no Spring, no database. */
class BookingTest {

  private static final Instant NOW = Instant.parse("2026-12-01T08:00:00Z");
  private static final UUID ORG = UUID.randomUUID();
  private static final UUID RESOURCE = UUID.randomUUID();
  private static final UUID OWNER = UUID.randomUUID();
  private static final UUID MANAGER = UUID.randomUUID();

  /** Up to 4 h, 30 min notice, 30 days ahead, 2 h cancellation notice. */
  private static final BookingRules RULES =
      new BookingRules(
          Duration.ofHours(4), Duration.ofMinutes(30), Duration.ofDays(30), Duration.ofHours(2));

  private static TimeSlot at(String start, String end) {
    return new TimeSlot(Instant.parse(start), Instant.parse(end));
  }

  /** 10:00–11:00 today: 2 h after NOW. */
  private static final TimeSlot TEN_TO_ELEVEN = at("2026-12-01T10:00:00Z", "2026-12-01T11:00:00Z");

  private static Booking book(TimeSlot slot, boolean needsApproval) {
    return Booking.request(ORG, RESOURCE, OWNER, slot, " Planning ", RULES, needsApproval, NOW);
  }

  @Nested
  class Requesting {

    @Test
    void confirmedWhenNoApprovalIsNeeded() {
      Booking booking = book(TEN_TO_ELEVEN, false);

      assertThat(booking.status()).isEqualTo(BookingStatus.CONFIRMED);
      assertThat(booking.snapshot().purpose()).isEqualTo("Planning");
      assertThat(booking.isOwnedBy(OWNER)).isTrue();
    }

    @Test
    void pendingWhenApprovalIsNeeded() {
      assertThat(book(TEN_TO_ELEVEN, true).status()).isEqualTo(BookingStatus.PENDING);
    }

    @Test
    void rejectsPastStart() {
      assertThatThrownBy(() -> book(at("2026-12-01T07:00:00Z", "2026-12-01T09:00:00Z"), false))
          .isInstanceOf(BookingRuleViolationException.class)
          .extracting("code")
          .isEqualTo("booking-in-the-past");
    }

    @Test
    void rejectsLongerThanMaxDuration() {
      assertThatThrownBy(() -> book(at("2026-12-01T10:00:00Z", "2026-12-01T14:01:00Z"), false))
          .extracting("code")
          .isEqualTo("booking-too-long");
    }

    @Test
    void acceptsExactlyMaxDuration() {
      assertThat(book(at("2026-12-01T10:00:00Z", "2026-12-01T14:00:00Z"), false)).isNotNull();
    }

    @Test
    void rejectsInsufficientNotice() {
      assertThatThrownBy(() -> book(at("2026-12-01T08:29:00Z", "2026-12-01T09:00:00Z"), false))
          .extracting("code")
          .isEqualTo("insufficient-notice");
    }

    @Test
    void acceptsExactlyMinNotice() {
      assertThat(book(at("2026-12-01T08:30:00Z", "2026-12-01T09:00:00Z"), false)).isNotNull();
    }

    @Test
    void rejectsTooFarInAdvance() {
      assertThatThrownBy(() -> book(at("2026-12-31T08:01:00Z", "2026-12-31T09:00:00Z"), false))
          .extracting("code")
          .isEqualTo("too-far-in-advance");
    }
  }

  @Nested
  class Deciding {

    @Test
    void managerApprovesPending() {
      Booking booking = book(TEN_TO_ELEVEN, true);

      booking.approve(MANAGER, NOW);

      assertThat(booking.status()).isEqualTo(BookingStatus.CONFIRMED);
      assertThat(booking.snapshot().decidedBy()).isEqualTo(MANAGER);
      assertThat(booking.snapshot().decidedAt()).isEqualTo(NOW);
    }

    @Test
    void managerRejectsPendingWithNote() {
      Booking booking = book(TEN_TO_ELEVEN, true);

      booking.reject(MANAGER, " Board meeting ", NOW);

      assertThat(booking.status()).isEqualTo(BookingStatus.REJECTED);
      assertThat(booking.status().holdsSlot()).isFalse();
      assertThat(booking.snapshot().decisionNote()).isEqualTo("Board meeting");
    }

    @Test
    void onlyPendingBookingsCanBeDecided() {
      Booking confirmed = book(TEN_TO_ELEVEN, false);

      assertThatThrownBy(() -> confirmed.approve(MANAGER, NOW))
          .extracting("code")
          .isEqualTo("invalid-status-transition");
      assertThatThrownBy(() -> confirmed.reject(MANAGER, null, NOW))
          .hasMessage("A confirmed booking cannot be rejected");
    }

    @Test
    void startedBookingCannotBeApproved() {
      Booking booking = book(TEN_TO_ELEVEN, true);

      assertThatThrownBy(() -> booking.approve(MANAGER, Instant.parse("2026-12-01T10:00:00Z")))
          .extracting("code")
          .isEqualTo("booking-already-started");
    }
  }

  @Nested
  class Cancelling {

    @Test
    void ownerCancelsBeforeTheWindowCloses() {
      Booking booking = book(at("2026-12-01T12:00:00Z", "2026-12-01T13:00:00Z"), false);

      booking.cancel(OWNER, false, RULES, Instant.parse("2026-12-01T08:00:00Z"));

      assertThat(booking.status()).isEqualTo(BookingStatus.CANCELLED);
      assertThat(booking.snapshot().cancelledBy()).isEqualTo(OWNER);
    }

    @Test
    void ownerCanCancelExactlyAtTheDeadline() {
      Booking booking = book(TEN_TO_ELEVEN, false);

      booking.cancel(OWNER, false, RULES, Instant.parse("2026-12-01T08:00:00Z"));

      assertThat(booking.status()).isEqualTo(BookingStatus.CANCELLED);
    }

    @Test
    void ownerCannotCancelConfirmedBookingInsideTheWindow() {
      Booking booking = book(TEN_TO_ELEVEN, false);

      assertThatThrownBy(
              () -> booking.cancel(OWNER, false, RULES, Instant.parse("2026-12-01T08:00:01Z")))
          .extracting("code")
          .isEqualTo("cancellation-window-closed");
      assertThat(booking.status()).isEqualTo(BookingStatus.CONFIRMED);
    }

    @Test
    void ownerCanWithdrawPendingRequestInsideTheWindow() {
      Booking booking = book(TEN_TO_ELEVEN, true);

      booking.cancel(OWNER, false, RULES, Instant.parse("2026-12-01T09:59:00Z"));

      assertThat(booking.status()).isEqualTo(BookingStatus.CANCELLED);
    }

    @Test
    void ownerCannotCancelAfterTheStart() {
      Booking booking = book(TEN_TO_ELEVEN, true);

      assertThatThrownBy(
              () -> booking.cancel(OWNER, false, RULES, Instant.parse("2026-12-01T10:00:00Z")))
          .extracting("code")
          .isEqualTo("booking-already-started");
    }

    @Test
    void managerCancelsInsideTheWindowAndEvenDuringTheBooking() {
      Booking booking = book(TEN_TO_ELEVEN, false);

      booking.cancel(MANAGER, true, RULES, Instant.parse("2026-12-01T10:30:00Z"));

      assertThat(booking.status()).isEqualTo(BookingStatus.CANCELLED);
      assertThat(booking.snapshot().cancelledBy()).isEqualTo(MANAGER);
    }

    @Test
    void nobodyCancelsAnEndedBooking() {
      Booking booking = book(TEN_TO_ELEVEN, false);

      assertThatThrownBy(
              () -> booking.cancel(MANAGER, true, RULES, Instant.parse("2026-12-01T11:00:00Z")))
          .extracting("code")
          .isEqualTo("booking-already-ended");
    }

    @Test
    void cancellingTwiceIsAnInvalidTransition() {
      Booking booking = book(TEN_TO_ELEVEN, false);
      booking.cancel(OWNER, false, RULES, NOW);

      assertThatThrownBy(() -> booking.cancel(OWNER, false, RULES, NOW))
          .extracting("code")
          .isEqualTo("invalid-status-transition");
    }

    @Test
    void rejectedBookingCannotBeCancelled() {
      Booking booking = book(TEN_TO_ELEVEN, true);
      booking.reject(MANAGER, null, NOW);

      assertThatThrownBy(() -> booking.cancel(MANAGER, true, RULES, NOW))
          .extracting("code")
          .isEqualTo("invalid-status-transition");
    }
  }

  @Test
  void snapshotRoundTripPreservesState() {
    Booking booking = book(TEN_TO_ELEVEN, true);
    booking.reject(MANAGER, "No", NOW);

    Booking restored = Booking.restore(booking.snapshot());

    assertThat(restored.snapshot()).isEqualTo(booking.snapshot());
  }
}

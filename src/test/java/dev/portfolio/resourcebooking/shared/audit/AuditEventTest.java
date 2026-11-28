package dev.portfolio.resourcebooking.shared.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AuditEventTest {

  private static final UUID ID = UUID.randomUUID();

  @Test
  void detailsAreImmutableStringsAndNullsAreSkipped() {
    AuditEvent event =
        AuditEvent.of(ID, ID, "booking.cancelled", "booking", ID)
            .with("status", 42)
            .with("x", null);

    assertThat(event.details()).containsExactly(java.util.Map.entry("status", "42"));
    assertThatThrownBy(() -> event.details().put("y", "z"))
        .isInstanceOf(UnsupportedOperationException.class);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "booking", "Booking.created", "booking.", "booking created", "a.b.c"})
  void rejectsMalformedActions(String action) {
    assertThatThrownBy(() -> AuditEvent.of(ID, ID, action, "booking", ID))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void acceptsHyphenatedActions() {
    assertThat(AuditEvent.of(ID, ID, "member.role-changed", "member", ID).action())
        .isEqualTo("member.role-changed");
  }
}

package dev.portfolio.resourcebooking.resource.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class BookableResourceTest {

  private static final Instant T0 = Instant.parse("2026-11-28T10:00:00.123456789Z");
  private static final Instant T1 = Instant.parse("2026-11-28T11:00:00Z");
  private static final Instant T2 = Instant.parse("2026-11-28T12:00:00Z");

  private static ResourceDetails details(String name) {
    return new ResourceDetails(name, ResourceType.ROOM, "  ", " HQ ", 8, false);
  }

  @Test
  void detailsAreNormalized() {
    ResourceDetails details = details("  Orion ");

    assertThat(details.name()).isEqualTo("Orion");
    assertThat(details.description()).isNull();
    assertThat(details.location()).isEqualTo("HQ");
  }

  @ParameterizedTest
  @ValueSource(ints = {0, -1, ResourceDetails.MAX_CAPACITY + 1})
  void rejectsInvalidCapacity(int capacity) {
    assertThatThrownBy(
            () -> new ResourceDetails("A", ResourceType.ROOM, null, null, capacity, false))
        .isInstanceOf(InvalidResourceException.class);
  }

  @Test
  void rejectsBlankName() {
    assertThatThrownBy(() -> details("   ")).isInstanceOf(InvalidResourceException.class);
  }

  @Test
  void createSetsTimestampsAtMicrosecondPrecision() {
    BookableResource resource = BookableResource.create(UUID.randomUUID(), details("Orion"), T0);

    assertThat(resource.getCreatedAt()).isEqualTo("2026-11-28T10:00:00.123456Z");
    assertThat(resource.getUpdatedAt()).isEqualTo(resource.getCreatedAt());
    assertThat(resource.isArchived()).isFalse();
    assertThat(resource.getVersion()).isZero();
  }

  @Test
  void updateReplacesDetails() {
    BookableResource resource = BookableResource.create(UUID.randomUUID(), details("Orion"), T0);

    resource.update(
        new ResourceDetails("Van 1", ResourceType.VEHICLE, "Diesel", null, null, true), T1);

    assertThat(resource.getName()).isEqualTo("Van 1");
    assertThat(resource.getType()).isEqualTo(ResourceType.VEHICLE);
    assertThat(resource.getCapacity()).isNull();
    assertThat(resource.isRequiresApproval()).isTrue();
    assertThat(resource.getUpdatedAt()).isEqualTo(T1);
  }

  @Test
  void archiveIsIdempotentAndBlocksUpdates() {
    BookableResource resource = BookableResource.create(UUID.randomUUID(), details("Orion"), T0);

    resource.archive(T1);
    resource.archive(T2);

    assertThat(resource.getArchivedAt()).isEqualTo(T1);
    assertThatThrownBy(() -> resource.update(details("New"), T2))
        .isInstanceOf(ResourceArchivedException.class);
  }
}

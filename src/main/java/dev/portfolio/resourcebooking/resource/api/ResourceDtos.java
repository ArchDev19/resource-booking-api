package dev.portfolio.resourcebooking.resource.api;

import dev.portfolio.resourcebooking.resource.domain.BookableResource;
import dev.portfolio.resourcebooking.resource.domain.ResourceDetails;
import dev.portfolio.resourcebooking.resource.domain.ResourceType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

final class ResourceDtos {

  private ResourceDtos() {}

  /** Used for both create (POST) and full replacement (PUT). */
  record ResourceRequest(
      @NotBlank @Size(max = 100) @Schema(example = "Meeting room Orion") String name,
      @NotNull @Schema(example = "ROOM") ResourceType type,
      @Size(max = 500) @Schema(example = "Video conferencing, whiteboard") String description,
      @Size(max = 200) @Schema(example = "HQ, 3rd floor") String location,
      @Min(1)
          @Max(ResourceDetails.MAX_CAPACITY)
          @Schema(example = "8", description = "Omit when it does not apply")
          Integer capacity,
      @NotNull @Schema(example = "false", description = "Bookings need a MANAGER's approval")
          Boolean requiresApproval) {

    ResourceDetails toDetails() {
      return new ResourceDetails(name, type, description, location, capacity, requiresApproval);
    }
  }

  record ResourceResponse(
      UUID id,
      String name,
      ResourceType type,
      String description,
      String location,
      Integer capacity,
      boolean requiresApproval,
      boolean archived,
      Instant createdAt,
      Instant updatedAt) {

    static ResourceResponse from(BookableResource resource) {
      return new ResourceResponse(
          resource.getId(),
          resource.getName(),
          resource.getType(),
          resource.getDescription(),
          resource.getLocation(),
          resource.getCapacity(),
          resource.isRequiresApproval(),
          resource.isArchived(),
          resource.getCreatedAt(),
          resource.getUpdatedAt());
    }
  }
}

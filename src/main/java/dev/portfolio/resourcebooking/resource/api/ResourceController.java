package dev.portfolio.resourcebooking.resource.api;

import dev.portfolio.resourcebooking.resource.api.ResourceDtos.ResourceRequest;
import dev.portfolio.resourcebooking.resource.api.ResourceDtos.ResourceResponse;
import dev.portfolio.resourcebooking.resource.application.ResourceService;
import dev.portfolio.resourcebooking.resource.domain.BookableResource;
import dev.portfolio.resourcebooking.resource.domain.ResourceFilter;
import dev.portfolio.resourcebooking.resource.domain.ResourceStatus;
import dev.portfolio.resourcebooking.resource.domain.ResourceType;
import dev.portfolio.resourcebooking.shared.openapi.OpenApiConfig;
import dev.portfolio.resourcebooking.shared.security.AuthenticatedUser;
import dev.portfolio.resourcebooking.shared.web.ETags;
import dev.portfolio.resourcebooking.shared.web.PageResponse;
import dev.portfolio.resourcebooking.shared.web.Paging;
import dev.portfolio.resourcebooking.shared.web.SortParser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/resources")
@Tag(name = "Resources", description = "Rooms, equipment and vehicles that can be booked")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
class ResourceController {

  /** Public sort fields → entity properties. Anything else is rejected. */
  static final SortParser SORT =
      new SortParser(
          Map.of("name", "name", "capacity", "capacity", "createdAt", "createdAt"),
          Sort.by("name"),
          "id");

  private final ResourceService resourceService;

  ResourceController(ResourceService resourceService) {
    this.resourceService = resourceService;
  }

  @PostMapping
  @Operation(summary = "Create a resource (MANAGER)")
  @ApiResponse(responseCode = "201", description = "Created; the ETag header holds its version")
  @ApiResponse(responseCode = "409", description = "An active resource already has this name")
  ResponseEntity<ResourceResponse> create(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID organizationId,
      @Valid @RequestBody ResourceRequest request) {
    BookableResource resource =
        resourceService.create(organizationId, AuthenticatedUser.idOf(jwt), request.toDetails());
    URI location =
        URI.create(
            "/api/v1/organizations/%s/resources/%s".formatted(organizationId, resource.getId()));
    return ResponseEntity.created(location)
        .eTag(ETags.of(resource.getVersion()))
        .body(ResourceResponse.from(resource));
  }

  @GetMapping
  @Operation(
      summary = "List and filter resources",
      description =
          "Any member sees active resources. status=ARCHIVED or ALL requires MANAGER. Sort by"
              + " name, capacity or createdAt; prefix with '-' for descending, e.g."
              + " sort=-capacity,name.")
  PageResponse<ResourceResponse> list(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID organizationId,
      @RequestParam(required = false) ResourceType type,
      @Parameter(description = "Case-insensitive substring of the name")
          @RequestParam(name = "q", required = false)
          @Size(max = 100)
          String query,
      @RequestParam(required = false) @Min(1) Integer minCapacity,
      @RequestParam(required = false) Boolean requiresApproval,
      @RequestParam(defaultValue = "ACTIVE") ResourceStatus status,
      @Parameter(description = "e.g. name or -capacity,name") @RequestParam(required = false)
          List<String> sort,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "" + Paging.DEFAULT_SIZE) @Min(1) @Max(Paging.MAX_SIZE)
          int size) {
    var filter = new ResourceFilter(type, query, minCapacity, requiresApproval, status);
    var result =
        resourceService.list(
            organizationId,
            AuthenticatedUser.idOf(jwt),
            filter,
            PageRequest.of(page, size, SORT.parse(sort)));
    return PageResponse.from(result, ResourceResponse::from);
  }

  @GetMapping("/{resourceId}")
  @Operation(summary = "Get a resource; the ETag header holds its version")
  @ApiResponse(responseCode = "404", description = "No such resource in this organization")
  ResponseEntity<ResourceResponse> get(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID organizationId,
      @PathVariable UUID resourceId) {
    BookableResource resource =
        resourceService.get(organizationId, AuthenticatedUser.idOf(jwt), resourceId);
    return withETag(resource);
  }

  @PutMapping("/{resourceId}")
  @Operation(
      summary = "Replace a resource (MANAGER)",
      description = "Requires If-Match with the ETag from the last read (optimistic concurrency).")
  @ApiResponse(responseCode = "412", description = "Modified since you read it (stale If-Match)")
  @ApiResponse(responseCode = "422", description = "The resource is archived")
  @ApiResponse(responseCode = "428", description = "Missing If-Match header")
  ResponseEntity<ResourceResponse> replace(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID organizationId,
      @PathVariable UUID resourceId,
      @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
      @Valid @RequestBody ResourceRequest request) {
    BookableResource resource =
        resourceService.update(
            organizationId,
            AuthenticatedUser.idOf(jwt),
            resourceId,
            ETags.expectedVersion(ifMatch),
            request.toDetails());
    return withETag(resource);
  }

  @DeleteMapping("/{resourceId}")
  @Operation(summary = "Archive a resource (MANAGER); idempotent")
  @ApiResponse(responseCode = "204", description = "Archived")
  ResponseEntity<Void> archive(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID organizationId,
      @PathVariable UUID resourceId) {
    resourceService.archive(organizationId, AuthenticatedUser.idOf(jwt), resourceId);
    return ResponseEntity.noContent().build();
  }

  private static ResponseEntity<ResourceResponse> withETag(BookableResource resource) {
    return ResponseEntity.ok()
        .eTag(ETags.of(resource.getVersion()))
        .body(ResourceResponse.from(resource));
  }
}
